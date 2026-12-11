package com.kyrox.ledger

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.runtime.remember
import androidx.core.view.WindowCompat

@Immutable
class Palette(
    val dark: Boolean,
    val bg: Color,
    val card: Color,
    val cardHigh: Color,
    val sheet: Color,
    val segment: Color,
    val sep: Color,
    val text: Color,
    val sub: Color,
    /** Last-task line on account cards: a step below [text], still >= 4.5:1 (see notes per theme). */
    val task: Color,
    val faint: Color,
    val accent: Color,
    val onAccent: Color,
    val onSel: Color,
    val green: Color,
    val orange: Color,
    val red: Color,
    /** Tint laid over the live-blurred backdrop of the nav bar and the sheets. */
    val panel: Color,
    val panelStroke: Color,
    /** Elevation tier 1: container / section surfaces (cards, grouped rows) lifted over [bg]. */
    val elev1: Color,
    /** Elevation tier 2: dialogs and the non-blur sheet fallback, above tier 1. */
    val elev2: Color,
    /** Elevation tier 3: floating menus and popups, the highest tier. */
    val elev3: Color,
    /** [panel] with the soft accent tint; used by the bottom nav bar only (sheets keep [panel]). */
    val navPanel: Color = panel,
    /** Theme-contents accent (already contrast-checked), or null = Auto: keep the theme's colours. */
    val contentAccent: Color? = null,
    /** The Transparency setting, 0..1 (0 = solid, no glass look). Read by [glassScrim]. */
    val transparency: Float = 0.5f
)

private val LightPalette = Palette(
    dark = false,
    bg = Color(0xFFF2F2F7), card = Color(0xFFFFFFFF), cardHigh = Color(0xFFEFEFF4),
    sheet = Color(0xF8F7F7FA), segment = Color(0xFFFFFFFF), sep = Color(0x1F3C3C43),
    // sub / faint are >= 4.5:1 on white, the grey page and the inset surfaces.
    text = Color(0xFF0B0B0F), sub = Color(0xFF636366), task = Color(0xFF48484A), faint = Color(0xFF6C6C70),
    accent = Color(0xFF007AFF), onAccent = Color(0xFFFFFFFF), onSel = Color(0xFF0B0B0F),
    green = Color(0xFF28A745), orange = Color(0xFFE08600), red = Color(0xFFE5392F),
    panel = Color(0x99F2F2F7), panelStroke = Color(0x26000000),
    // Light layers by shadow over the grey page, so every tier stays white.
    elev1 = Color(0xFFFFFFFF), elev2 = Color(0xFFFFFFFF), elev3 = Color(0xFFFFFFFF)
)

/** Dark: the default dark look (soft near-black page); the elevation tiers sit a step above it. */
private val DarkPalette = Palette(
    dark = true,
    bg = Color(0xFF151515), card = Color(0xFF151515), cardHigh = Color(0xFF1B1B19),
    sheet = Color(0xFF151515), segment = Color(0xFF2A2A2C), sep = Color(0x33FFFFFF),
    text = Color(0xFFF5F5F7), sub = Color(0xFFBDBDC3), task = Color(0xFFD1D1D6), faint = Color(0xFF93939A),
    accent = Color(0xFF0A84FF), onAccent = Color(0xFFFFFFFF), onSel = Color(0xFFFFFFFF),
    green = Color(0xFF30D158), orange = Color(0xFFFF9F0A), red = Color(0xFFFF453A),
    panel = Color(0xA6151515), panelStroke = Color(0x1FFFFFFF),
    // Each tier up is a step lighter so layers read without shadows.
    elev1 = Color(0xFF20201E), elev2 = Color(0xFF2A2A27), elev3 = Color(0xFF353532)
)

/** Dark with the "True black" switch on: pure #000 page, cards and sheets (saves power on OLED). */
private val TrueBlackPalette = Palette(
    dark = true,
    bg = Color(0xFF000000), card = Color(0xFF000000), cardHigh = Color(0xFF0E0E0E),
    sheet = Color(0xFF000000), segment = Color(0xFF2A2A2C), sep = Color(0x33FFFFFF),
    text = Color(0xFFF5F5F7), sub = Color(0xFFBDBDC3), task = Color(0xFFD1D1D6), faint = Color(0xFF93939A),
    accent = Color(0xFF0A84FF), onAccent = Color(0xFFFFFFFF), onSel = Color(0xFFFFFFFF),
    green = Color(0xFF30D158), orange = Color(0xFFFF9F0A), red = Color(0xFFFF453A),
    panel = Color(0xA6000000), panelStroke = Color(0x1FFFFFFF),
    elev1 = Color(0xFF20201E), elev2 = Color(0xFF2A2A27), elev3 = Color(0xFF353532)
)

val LocalPalette = staticCompositionLocalOf { DarkPalette }

// ---------------------------------------------------------------------------------------------
// Hairline borders: ONE stroke width and two colour tokens for every surface in the app.
// Use Modifier.hairlineBorder(shape[, active]) from Components.kt, or HairlineWidth + these colours
// directly where a Modifier does not fit (drawn rims, dividers, text fields).
// ---------------------------------------------------------------------------------------------

/** Width of every border and divider. */
val HairlineWidth = 0.5.dp

/** Subtle resting border for cards, containers, inputs, chips, sheets, dialogs, menus and dividers. */
val Palette.hairline: Color
    get() = if (dark) Color(0x12FFFFFF) else Color(0x2E3C3C43)

/** Slightly stronger border for active / selected / focused states. */
val Palette.hairlineActive: Color
    get() = when {
        dark -> Color(0x85FFFFFF)
        else -> Color(0x803C3C43)
    }

// ---------------------------------------------------------------------------------------------
// Surface elevation: page bg < section surface < dialog / sheet < menu. Account / group cards and
// Account / group cards sit on [sectionSurface]; only the nav bar keeps its own colour ([Palette.panel]).
// ---------------------------------------------------------------------------------------------

/** Cards, grouped rows and stat strips sitting directly on the page or inside a sheet. */
val Palette.sectionSurface: Color get() = level1

// Tonal steps (new). Dark layers by fill over the #000000 canvas; Light layers by white-on-grey plus shadow.
//   Level 1: cards and grouped sections      Level 2: nested containers / inner blocks / controls
//   Level 3: dialogs, sheets (no-blur fallback) and menus
// [sectionSurface] is now an alias of [level1], so account / group cards share the same fill as every other card.

/**
 * Running status blue (pill and card edge). A functional colour like green Ready and orange Cooling: it is fixed
 * per light/dark and never follows the user's accent.
 */
val Palette.running: Color get() = if (dark) Color(0xFF0A84FF) else Color(0xFF007AFF)

/** Level 1: static cards and grouped sections. Dark: cool slate step above black. Light: white over the grey canvas. */
val Palette.level1: Color get() = if (dark) Color(0xFF20201E) else elev1

/** Level 2: nested containers, active rows, inner blocks, controls. One step above Level 1 (Light: [Palette.cardHigh]). */
val Palette.level2: Color get() = if (dark) Color(0xFF2A2A27) else cardHigh

/** Level 3: dialogs, sheets and menus. The highest layer (Light: white, separated by shadow and hairline). */
val Palette.level3: Color get() = if (dark) Color(0xFF353532) else elev3

/**
 * Squircle plate behind service logos: soft slate in dark, soft neutral in Light, each with a faint touch of the
 * user\'s accent so the plate belongs to the theme. Always one step off the card it sits on.
 */
val Palette.logoPlate: Color
    get() = lerp(if (dark) Color(0xFF302F2C) else Color(0xFFEDEEF3), accent.copy(alpha = 1f), 0.05f)

/** AlertDialog container. */
val Palette.dialogSurface: Color get() = level3

/** Bottom-sheet fill when the live blur is unavailable (pre-Android 12). */
val Palette.sheetSurface: Color get() = if (dark) level3 else sheet

/** Popup menu card. */
val Palette.menuSurface: Color get() = level3

/**
 * Controls and inner blocks resting ON a card or sheet ([Palette.level2]). Light keeps [Palette.cardHigh]
 * (grey on white); dark steps up to a cool slate. Derived only, no base colour changes.
 */
val Palette.insetSurface: Color get() = level2

private fun Color.scaled(m: Float): Color = copy(alpha = (alpha * m).coerceIn(0.04f, 0.96f))

/** How far a surface colour moves toward the accent in soft mode (its own alpha is untouched). */
private const val SOFT_TINT = 0.4f

/** Soft accent tint: shifts the colour toward [accent] but keeps its alpha, so the transparency
 *  slider and the live blur behave exactly as without an accent. */
private fun Color.softTint(accent: Color?, strength: Float = SOFT_TINT): Color {
    if (accent == null) return this
    return lerp(copy(alpha = 1f), accent.copy(alpha = 1f), strength).copy(alpha = alpha)
}

/** Faint white lift on dark glass panels (dialogs, menus, nav bar): just enough to separate them from the page. */
private const val GLASS_TINT = 0.25f

private fun contrast(a: Color, b: Color): Float {
    val l1 = a.luminance()
    val l2 = b.luminance()
    return (maxOf(l1, l2) + 0.05f) / (minOf(l1, l2) + 0.05f)
}

/** Nudges [this] toward white (dark themes) or black (light) until it reads >= 4.5:1 on [surface]. */
private fun Color.readableOn(surface: Color, dark: Boolean): Color {
    var c = copy(alpha = 1f)
    var i = 0
    while (contrast(c, surface) < 4.5f && i < 24) {
        c = lerp(c, if (dark) Color.White else Color.Black, 0.1f)
        i++
    }
    return c
}

/** Name colour (group / account names): the content accent when set, else the theme's [base]. */
fun Palette.nameColor(base: Color): Color = contentAccent ?: base

/** Same for dimmed names (idle / not in use): the accent, pulled halfway toward the dim colour. */
fun Palette.dimNameColor(): Color = contentAccent?.let { lerp(it, sub, 0.5f) } ?: sub

/** Applies the user's accent colour and transparency on top of the theme's base palette. */
private fun Palette.tuned(a: Appearance): Palette {
    // Higher "transparency" = more see-through = lower fill opacity. 0.5 is the designed value.
    val m = 1.6f - 1.2f * a.transparency
    val pick = a.accent.color
    val acc = pick ?: accent
    // Contrast reference for text drawn in the content accent.
    val ref = if (dark) bg else card
    val content = a.contentAccent.color?.readableOn(ref, dark)
    return Palette(
        dark = dark, bg = bg,
        card = card,
        cardHigh = cardHigh,
        sheet = sheet,
        segment = segment,
        sep = sep, text = text, sub = sub, task = task, faint = faint,
        accent = acc, onAccent = onAccent, onSel = onSel,
        green = green, orange = orange, red = red,
        panel = panel.scaled(m), panelStroke = panelStroke,
        elev1 = elev1, elev2 = elev2, elev3 = elev3,
        navPanel = panel
            .softTint(if (dark && a.glassTint) Color.White else null, GLASS_TINT)
            .softTint(pick).scaled(m), contentAccent = content,
        transparency = a.transparency
    )
}

/** Screen background: flat theme colour. */
fun Modifier.appBackground(p: Palette): Modifier = this.background(p.bg)

/** Resolves [ThemeMode.AUTO] against the phone's current light/dark setting; other modes pass through. */
@Composable
@ReadOnlyComposable
fun ThemeMode.resolved(): ThemeMode =
    if (this == ThemeMode.AUTO) {
        if (isSystemInDarkTheme()) ThemeMode.DARK else ThemeMode.LIGHT
    } else this

/** Highest phone font-size setting the app follows. */
private const val MAX_SYSTEM_FONT_SCALE = 1.15f

@Composable
fun LedgerTheme(mode: ThemeMode, appearance: Appearance, content: @Composable () -> Unit) {
    val resolved = mode.resolved()
    val base = when {
        resolved == ThemeMode.LIGHT -> LightPalette
        appearance.trueBlack -> TrueBlackPalette
        else -> DarkPalette
    }
    val p = remember(resolved, appearance) { base.tuned(appearance) }
    val scheme = if (p.dark) {
        darkColorScheme(
            primary = p.accent, onPrimary = p.onAccent, background = p.bg, onBackground = p.text,
            surface = p.cardHigh, onSurface = p.text, surfaceVariant = p.cardHigh,
            onSurfaceVariant = p.sub, outline = p.sep, outlineVariant = p.sep, error = p.red,
            surfaceContainerHigh = Color(0xFF1C1C1E), surfaceContainerHighest = Color(0xFF2C2C2E)
        )
    } else {
        lightColorScheme(
            primary = p.accent, onPrimary = p.onAccent, background = p.bg, onBackground = p.text,
            surface = p.card, onSurface = p.text, surfaceVariant = p.cardHigh,
            onSurfaceVariant = p.sub, outline = p.sep, outlineVariant = p.sep, error = p.red,
            surfaceContainerHigh = p.card, surfaceContainerHighest = p.cardHigh
        )
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !p.dark
            controller.isAppearanceLightNavigationBars = !p.dark
        }
    }
    // Text size: the phone's font setting (capped at 1.15x so a very large system setting cannot break the
    // layouts), times the in-app Text size setting, plus a small bump on dark themes where small text read poorly.
    val outer = LocalDensity.current
    val bonus = if (resolved == ThemeMode.LIGHT) 1f else 1.06f
    val density = remember(outer, appearance.fontScale, bonus) {
        Density(outer.density, outer.fontScale.coerceAtMost(MAX_SYSTEM_FONT_SCALE) * appearance.fontScale * bonus)
    }
    CompositionLocalProvider(LocalPalette provides p, LocalDensity provides density) {
        MaterialTheme(colorScheme = scheme, typography = AppTypography) {
            ProvideTextStyle(TextStyle(fontFamily = AppFont, lineHeight = AppLineHeight, lineHeightStyle = AppLineHeightStyle), content)
        }
    }
}

/**
 * Default line spacing for all text that does not set its own lineHeight. OnePlus Sans has tall
 * built-in metrics, so without this multi-line text looks double-spaced.
 */
val AppLineHeight = 1.28.em
val AppLineHeightStyle = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.None
)

/**
 * The app font: OnePlus Sans in three weights. Weights without a file (SemiBold) use the nearest
 * heavier one, so SemiBold text shows as Bold.
 */
val AppFont = FontFamily(
    Font(R.font.oneplus_sans_regular, FontWeight.Normal),
    Font(R.font.oneplus_sans_medium, FontWeight.Medium),
    Font(R.font.oneplus_sans_bold, FontWeight.Bold)
)

/** Thin face used only for the tiny "Collab" label under the linked-rings icon (Open Sans Light, Apache 2.0). */
val CollabFont = FontFamily(Font(R.font.open_sans_light, FontWeight.Light))

/**
 * Material3 typography with every style set to [AppFont]. Without this, Material components that apply
 * their own styles (AlertDialog title/body, TextButton, chips, text fields) fall back to the system font.
 * Sizes, weights and line heights stay Material's defaults; only the family changes.
 */
val AppTypography: Typography = Typography().let { t ->
    t.copy(
        displayLarge = t.displayLarge.copy(fontFamily = AppFont),
        displayMedium = t.displayMedium.copy(fontFamily = AppFont),
        displaySmall = t.displaySmall.copy(fontFamily = AppFont),
        headlineLarge = t.headlineLarge.copy(fontFamily = AppFont),
        headlineMedium = t.headlineMedium.copy(fontFamily = AppFont),
        headlineSmall = t.headlineSmall.copy(fontFamily = AppFont),
        titleLarge = t.titleLarge.copy(fontFamily = AppFont),
        titleMedium = t.titleMedium.copy(fontFamily = AppFont),
        titleSmall = t.titleSmall.copy(fontFamily = AppFont),
        bodyLarge = t.bodyLarge.copy(fontFamily = AppFont),
        bodyMedium = t.bodyMedium.copy(fontFamily = AppFont),
        bodySmall = t.bodySmall.copy(fontFamily = AppFont),
        labelLarge = t.labelLarge.copy(fontFamily = AppFont),
        labelMedium = t.labelMedium.copy(fontFamily = AppFont),
        labelSmall = t.labelSmall.copy(fontFamily = AppFont)
    )
}
