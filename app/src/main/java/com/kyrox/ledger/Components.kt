package com.kyrox.ledger

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

// ---------------------------------------------------------------------------------------------
// Interaction helpers
// ---------------------------------------------------------------------------------------------

/** iOS style tap: no ripple, the element just dims while pressed. */
@Composable
fun Modifier.pressable(onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val alpha by animateFloatAsState(if (pressed) 0.55f else 1f, pTween(90), label = "press")
    return this
        .graphicsLayer { this.alpha = alpha }
        .clickable(interactionSource = source, indication = null, onClick = onClick)
}

/** [pressable] that also tells screen readers what kind of control this is (button, checkbox, tab...). */
@Composable
fun Modifier.pressable(role: Role, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val alpha by animateFloatAsState(if (pressed) 0.55f else 1f, pTween(90), label = "press")
    return this
        .graphicsLayer { this.alpha = alpha }
        .clickable(interactionSource = source, indication = null, role = role, onClick = onClick)
}

/**
 * [pressable] plus a long press. Same dim-while-held feedback; the long press buzzes (CONFIRM) and then runs
 * [onLongClick] instead of [onClick] (the tap is not fired after a long press). The labels are what screen
 * readers announce for each gesture.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.pressableLong(
    onClick: () -> Unit,
    /** Null = no long press (the modifier then behaves like [pressable]). */
    onLongClick: (() -> Unit)?,
    onClickLabel: String? = null,
    onLongClickLabel: String? = null
): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val alpha by animateFloatAsState(if (pressed) 0.55f else 1f, pTween(90), label = "press")
    val buzz = rememberHaptic()
    return this
        .graphicsLayer { this.alpha = alpha }
        .combinedClickable(
            interactionSource = source,
            indication = null,
            onClickLabel = onClickLabel,
            onClick = onClick,
            onLongClickLabel = if (onLongClick != null) onLongClickLabel else null,
            onLongClick = if (onLongClick != null) ({ buzz(Haptic.CONFIRM); onLongClick() }) else null
        )
}

/**
 * Press feedback for the card buttons (Check in, Set timer, New task...): the whole button shrinks a little
 * while held, with no dimming. Apply it FIRST in the chain (before size, glow, clip and background) so the
 * glow, border and label all scale together; pair it with a [clickable] that shares [source].
 */
@Composable
fun Modifier.pressShrink(source: MutableInteractionSource, to: Float = 0.96f): Modifier {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) to else 1f, pTween(90), label = "pressShrink")
    return this.graphicsLayer { scaleX = scale; scaleY = scale }
}

/** Plain tap without any visual feedback (used for scrims). */
@Composable
fun Modifier.silentTap(onClick: () -> Unit): Modifier =
    this.clickable(
        interactionSource = remember { MutableInteractionSource() },
        indication = null,
        onClick = onClick
    )

/**
 * The app-wide 0.5dp hairline frame (width = [HairlineWidth], colours from Theme.kt). [active] selects the
 * brighter selected / focused colour. Apply AFTER clip/background so the stroke sits on the surface edge.
 */
@Composable
fun Modifier.hairlineBorder(shape: Shape, active: Boolean = false): Modifier {
    val p = LocalPalette.current
    return this.border(BorderStroke(HairlineWidth, if (active) p.hairlineActive else p.hairline), shape)
}

/** Hairline frame in an explicit colour (tinted buttons and pills). */
fun Modifier.hairlineBorder(shape: Shape, color: Color): Modifier =
    this.border(BorderStroke(HairlineWidth, color), shape)

/**
 * Level 1 surface for static cards and grouped sections: a stepped fill ([Palette.level1]) framed by the
 * hairline, plus a very soft shadow on Light (dark themes layer by fill alone).
 * Account / group cards (frostedCard in Blur.kt, the draggable ones) are intentionally untouched.
 */
@Composable
fun Modifier.cardSurface(shape: Shape): Modifier {
    val p = LocalPalette.current
    return this
        .surfaceShadow(shape)
        .clip(shape)
        .background(p.level1)
        .hairlineBorder(shape)
}

/** The very soft tier-1 shadow (Light only; dark themes layer by fill). Apply BEFORE clip / background. */
@Composable
fun Modifier.surfaceShadow(shape: Shape): Modifier {
    val p = LocalPalette.current
    return this.shadow(
        elevation = if (p.dark) 0.dp else 1.dp,
        shape = shape,
        clip = false,
        ambientColor = Color(0x14000000),
        spotColor = Color(0x1A000000)
    )
}

// ---------------------------------------------------------------------------------------------
// Avatar (default picture, or the photo you picked)
// ---------------------------------------------------------------------------------------------

/**
 * The picture of an account. Without a photo it shows an animal: the plain style, or the
 * graded style when [orb] is set (old orb values map to an animal), so every account has a stable look.
 */
@Composable
fun AvatarImage(bitmap: ImageBitmap?, size: Dp, seed: String = "", animal: String? = null, orb: String? = null) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap, contentDescription = null,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
            )
        } else {
            if (orb != null) AnimalAvatar(orb, size, orb, gradient = true) else AnimalAvatar(animal, size, seed)
        }
    }
}

@Composable
fun Avatar(photo: String, size: Dp, seed: String = "") {
    val bitmap = remember(photo) { if (isGeneratedPhoto(photo)) null else PhotoCache.load(photo) }
    AvatarImage(bitmap, size, seed, animalIdOf(photo), orbSeedOf(photo))
}

// ---------------------------------------------------------------------------------------------
// Text pieces
// ---------------------------------------------------------------------------------------------

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Text(
        text = text.uppercase(),
        color = p.faint,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.6.sp,
        modifier = modifier.padding(start = 4.dp, bottom = 5.dp, top = 16.dp)
    )
}

@Composable
fun PillTag(text: String, color: Color) {
    Text(
        text = text,
        color = color,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .widthIn(max = 110.dp)
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.12f))
            .hairlineBorder(RoundedCornerShape(50), color.copy(alpha = 0.35f))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

/**
 * The same soft status pill for a [StatusFilter] value, so every list shows status the same way:
 * green READY, blue RUNNING, orange COOLING (blinking dot) and grey NOT IN USE. Display only; the status itself
 * always comes from the caller's existing logic. [StatusFilter.ALL] draws nothing.
 */
@Composable
fun StatusPill(status: StatusFilter) {
    val p = LocalPalette.current
    when (status) {
        StatusFilter.READY -> StatusPill("READY", p.green)
        StatusFilter.RUNNING -> StatusPill("RUNNING", p.running)
        StatusFilter.COOLING -> StatusPill("COOLING", p.orange, blink = true)
        StatusFilter.NOT_IN_USE -> StatusPill("NOT IN USE", p.sub)
        StatusFilter.ALL -> Unit
    }
}

/**
 * True for the first half of every second and false for the second half, on the wall clock, so
 * every blinking dot on screen is in step. It only runs while [enabled] and the app is visible
 * (it stops in the background), and it changes state twice a second, not every frame.
 */
@Composable
private fun rememberBlinkPhase(enabled: Boolean): Boolean {
    var on by remember { mutableStateOf(true) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(enabled, owner) {
        if (!enabled) {
            on = true
            return@LaunchedEffect
        }
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val t = System.currentTimeMillis()
                on = (t / 500L) % 2L == 0L
                delay(500L - t % 500L)
            }
        }
    }
    return on
}

/**
 * Soft status pill: a dot and the label in [color], on a 16% tint of it. Used on the account cards.
 * With [blink] the dot fades down and up once a second; it stays steady when the system's
 * "remove animations" setting is on.
 */
@Composable
fun StatusPill(label: String, color: Color, blink: Boolean = false) {
    val blinking = blink && !rememberReducedMotion()
    val phase = rememberBlinkPhase(blinking)
    val dotAlpha by animateFloatAsState(
        targetValue = if (blinking && !phase) 0.2f else 1f,
        animationSpec = pTween(300), label = "statusDot"
    )
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.16f))
            .padding(start = 7.dp, end = 10.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(5.dp)
                .graphicsLayer { this.alpha = dotAlpha }
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            label, color = color, fontSize = 8.5.sp, lineHeight = 12.sp,
            fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp, maxLines = 1
        )
    }
}

@Composable
fun PillChip(
    text: String,
    selected: Boolean,
    leading: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    val p = LocalPalette.current
    val haptic = rememberHaptic()
    val selectedBg = if (p.dark) Color(0x33FFFFFF) else Color(0x14000000)
    Box(
        Modifier
            .heightIn(min = 44.dp)
            .pressable(Role.Button) { haptic(Haptic.SELECT); onClick() }
            .semantics { this.selected = selected },
        contentAlignment = Alignment.Center
    ) {
        Row(
            Modifier
                .clip(RoundedCornerShape(50))
                .background(if (selected) selectedBg else p.insetSurface)
                .hairlineBorder(RoundedCornerShape(50), active = selected)
                .padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (leading != null) {
                leading()
                Box(Modifier.width(5.dp))
            }
            Text(
                text = text,
                color = if (selected) p.onSel else p.sub,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Buttons (dim and quiet)
// ---------------------------------------------------------------------------------------------

// ---------------------------------------------------------------------------------------------
// Lit glass buttons: top-lit gradient fill, a rim lit from the top, and (filled buttons) a soft glow.
// ---------------------------------------------------------------------------------------------

/** The app-wide corner scale: containers, cards, inputs and strips use [AppCardCorner]; chips, tags and buttons are pills. */
internal val AppCardCorner = 24.dp
internal val AppCardShape = RoundedCornerShape(AppCardCorner)
internal val AppPillShape = RoundedCornerShape(50)

private val ButtonShape = RoundedCornerShape(50)

/** Width of the crisp rim on the solid (white) buttons and the green Check in button. */
internal val ButtonRimWidth = 1.5.dp

/** Fill of the solid white buttons: a touch grey so the white rim reads against it (dark themes). */
internal val WhiteButtonFill = Color(0xFFE4E4E4)

/** Rim colour for a solid button of the current theme: white on dark themes, a lifted tint of the fill on Light. */
internal fun whiteButtonRim(p: Palette): Color = if (p.dark) Color.White else lerp(p.text, Color.White, 0.35f)

/**
 * Crisp rim like the calendar widget's: a [ButtonRimWidth] line in [rim] on the edge, with a faint dark line just
 * inside it. Drawn over the fill and under nothing else, so it never changes the button's size or tap area.
 */
internal fun Modifier.buttonRim(shape: RoundedCornerShape, rim: Color): Modifier = this.drawWithContent {
    drawContent()
    val w = ButtonRimWidth.toPx()
    val r = minOf(shape.topStart.toPx(size, this), size.height / 2f)
    drawRoundRect(
        color = rim,
        topLeft = Offset(w / 2f, w / 2f),
        size = Size(size.width - w, size.height - w),
        cornerRadius = CornerRadius(maxOf(r - w / 2f, 0f)),
        style = Stroke(width = w)
    )
    val inner = 1.dp.toPx()
    drawRoundRect(
        color = Color.Black.copy(alpha = 0.06f),
        topLeft = Offset(w + inner / 2f, w + inner / 2f),
        size = Size(size.width - 2f * w - inner, size.height - 2f * w - inner),
        cornerRadius = CornerRadius(maxOf(r - w - inner / 2f, 0f)),
        style = Stroke(width = inner)
    )
}

/** Rim lit from the top (same recipe as the nav bar's rim), drawn over the fill and under the label. */
internal fun Modifier.litRim(shape: RoundedCornerShape, dark: Boolean): Modifier = this.drawBehind {
    val top = if (dark) 0.22f else 0.55f
    drawRoundRect(
        brush = Brush.verticalGradient(
            0f to Color.White.copy(alpha = top),
            0.5f to Color.White.copy(alpha = 0.03f),
            1f to Color.White.copy(alpha = 0.06f)
        ),
        cornerRadius = CornerRadius(minOf(shape.topStart.toPx(size, this), size.height / 2f)),
        style = Stroke(width = 0.75.dp.toPx())
    )
}

/** A few faint, growing outlines of the button's own colour: a soft glow with no blur cost. */
private fun Modifier.buttonGlow(color: Color, dark: Boolean): Modifier = this.drawBehind {
    val k = if (dark) 1f else 0.6f
    listOf(2.dp to 0.10f, 5.dp to 0.06f, 9.dp to 0.03f).forEach { (grow, a) ->
        val g = grow.toPx()
        drawRoundRect(
            color = color.copy(alpha = a * k),
            topLeft = Offset(-g, -g),
            size = Size(size.width + 2f * g, size.height + 2f * g),
            cornerRadius = CornerRadius(size.height / 2f + g)
        )
    }
}

@Composable
fun FilledButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color = LocalPalette.current.accent,
    height: Dp = 44.dp,
    fontSize: TextUnit = 15.sp
) {
    val p = LocalPalette.current
    val haptic = rememberHaptic()
    // The normal (accent) button is the solid white one, like "Keep checked in". Red / green stay tinted.
    val solid = color == p.accent
    val ink = if (p.dark) Color(0xFF191919) else Color.White
    val label = if (solid) ink else if (p.dark) lerp(color, Color.White, 0.45f) else color
    // A double tap must not run the action twice (Add account, Save, Create group, Check in...).
    val lastTap = remember { longArrayOf(-10_000L) }
    val source = remember { MutableInteractionSource() }
    Box(
        modifier
            .pressShrink(source)
            .height(height)
            .then(if (enabled && !solid) Modifier.buttonGlow(color, p.dark) else Modifier)
            .clip(ButtonShape)
            .then(
                if (solid) Modifier
                    .background(if (enabled && p.dark) WhiteButtonFill else p.text.copy(alpha = if (enabled) 1f else 0.22f))
                    .then(if (enabled) Modifier.buttonRim(ButtonShape, whiteButtonRim(p)) else Modifier)
                else Modifier
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                color.copy(alpha = if (enabled) 0.28f else 0.10f),
                                color.copy(alpha = if (enabled) 0.10f else 0.05f)
                            )
                        )
                    )
                    .hairlineBorder(ButtonShape, color.copy(alpha = if (enabled) 0.55f else 0.2f))
                    .litRim(ButtonShape, p.dark)
            )
            // One place for the buzz: a confirm tap when it works, the error buzz when it is disabled.
            .clickable(interactionSource = source, indication = null, role = Role.Button) {
                if (enabled) {
                    val tapped = android.os.SystemClock.uptimeMillis()
                    if (tapped - lastTap[0] >= 700L) {
                        lastTap[0] = tapped
                        haptic(Haptic.CONFIRM)
                        onClick()
                    }
                } else {
                    haptic(Haptic.ERROR)
                }
            }
            .semantics { if (!enabled) disabled() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text, color = if (solid && !enabled) p.text.copy(alpha = 0.5f) else label.copy(alpha = if (enabled) 1f else 0.4f),
            fontSize = fontSize, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

/** The solid green button, identical to the Check in button in the check-in dialog (fill, light-green rim, white ink). */
@Composable
fun GreenSolidButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 44.dp,
    fontSize: TextUnit = 15.sp
) {
    val p = LocalPalette.current
    val haptic = rememberHaptic()
    val fill = if (p.dark) Color(0xFF30D158) else Color(0xFF1F8E3E)
    val ink = Color.White
    val rim = if (p.dark) Color(0xFF9CF2B4) else Color(0xFF7FD196)
    val lastTap = remember { longArrayOf(-10_000L) }
    val source = remember { MutableInteractionSource() }
    Box(
        modifier
            .pressShrink(source)
            .height(height)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(ButtonShape)
            .background(fill)
            .buttonRim(ButtonShape, rim)
            .clickable(interactionSource = source, indication = null, role = Role.Button) {
                if (enabled) {
                    val tapped = android.os.SystemClock.uptimeMillis()
                    if (tapped - lastTap[0] >= 700L) {
                        lastTap[0] = tapped
                        haptic(Haptic.CONFIRM)
                        onClick()
                    }
                } else {
                    haptic(Haptic.ERROR)
                }
            }
            .semantics { if (!enabled) disabled() },
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = ink, fontSize = fontSize, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun TintButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color? = null,
    height: Dp = 44.dp,
    fontSize: TextUnit = 15.sp
) {
    val p = LocalPalette.current
    val haptic = rememberHaptic()
    val tone = color ?: p.text
    val label = if (color != null && p.dark) lerp(color, Color.White, 0.3f) else tone
    val source = remember { MutableInteractionSource() }
    Box(
        modifier
            .pressShrink(source)
            .height(height)
            .clip(ButtonShape)
            .background(if (color != null) color.copy(alpha = 0.12f) else if (p.dark) Color.White.copy(alpha = 0.13f) else p.insetSurface)
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = if (p.dark) 0.10f else 0.45f),
                        Color.White.copy(alpha = if (p.dark) 0.03f else 0f)
                    )
                )
            )
            .then(
                if (color != null) Modifier.hairlineBorder(ButtonShape, color.copy(alpha = 0.4f))
                else Modifier.hairlineBorder(ButtonShape)
            )
            .litRim(ButtonShape, p.dark)
            .clickable(interactionSource = source, indication = null, role = Role.Button) { haptic(Haptic.SELECT); onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text, color = label, fontSize = fontSize, fontWeight = FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun RoundIconButton(
    onClick: () -> Unit,
    /** Spoken by TalkBack. Always give one for icon-only buttons drawn with a custom glyph. */
    description: String = "",
    /** Touch area. The drawn circle is 36dp, same as the Prompt board info button; pass 48.dp in a toolbar. */
    hit: Dp = 34.dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val p = LocalPalette.current
    val haptic = rememberHaptic()
    Box(
        modifier
            .size(hit)
            .pressable(Role.Button) { haptic(Haptic.TICK); onClick() }
            .then(
                if (description.isEmpty()) Modifier
                else Modifier.semantics { role = Role.Button; contentDescription = description }
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(p.accent.copy(alpha = 0.14f))
                .hairlineBorder(CircleShape, p.accent.copy(alpha = 0.45f)),
            contentAlignment = Alignment.Center
        ) { content() }
    }
}

/**
 * Labelled toolbar button (icon + text) used for "Filter" and "Sort" on the Accounts tab. [active] draws
 * the selected look so state is visible without relying on colour. Touch area is at least 44dp tall.
 */
@Composable
fun ToolbarPill(
    label: String,
    active: Boolean,
    description: String,
    onClick: () -> Unit,
    icon: @Composable () -> Unit
) {
    val p = LocalPalette.current
    val haptic = rememberHaptic()
    val selectedBg = if (p.dark) Color(0x33FFFFFF) else Color(0x14000000)
    val shape = RoundedCornerShape(50)
    Box(
        Modifier
            .heightIn(min = 44.dp)
            .pressable(Role.Button) { haptic(Haptic.TICK); onClick() }
            .semantics { role = Role.Button; contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Row(
            Modifier
                .clip(shape)
                .background(if (active) selectedBg else p.insetSurface)
                .hairlineBorder(shape, active = active)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            icon()
            Spacer(Modifier.width(6.dp))
            Text(
                label, color = if (active) p.onSel else p.sub, fontSize = 13.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Inputs
// ---------------------------------------------------------------------------------------------

/**
 * [next] is [old] after a type/paste that would exceed [max]. Finds the inserted text (what sits
 * between the unchanged start and end) and cuts only that to the room left, so a paste in the
 * middle of a field never eats the text after the cursor.
 */
private fun trimInsertToLimit(old: String, next: String, max: Int): String {
    val shortest = minOf(old.length, next.length)
    var pre = 0
    while (pre < shortest && old[pre] == next[pre]) pre++
    var suf = 0
    while (suf < shortest - pre && old[old.length - 1 - suf] == next[next.length - 1 - suf]) suf++
    val removed = old.length - pre - suf
    val room = (max - (old.length - removed)).coerceAtLeast(0)
    val inserted = next.substring(pre, next.length - suf)
    return next.substring(0, pre) + inserted.take(room) + next.substring(next.length - suf)
}

/**
 * Text field with an iOS-style "Done" accessory under it while it has focus.
 * [onCommit] (when given) is the field's save action: it runs on Done and when focus leaves
 * the field, and Done then confirms with a "Saved" tick. The field also scrolls itself into
 * view above the keyboard.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun IosField(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minLines: Int = 1,
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.Sentences,
    onCommit: (() -> Unit)? = null,
    /** When true, Done does nothing at all while [value] is empty or only whitespace. */
    doneRequiresText: Boolean = false,
    /** Runs after Done has saved and dismissed the keyboard (only for non-blank text if [doneRequiresText]). */
    onDone: (() -> Unit)? = null,
    /**
     * Optional character limit with a live "n/max" counter while the field has focus. Typing and
     * pasting stop at the limit: the part that fits is kept, the rest is dropped, and the red
     * "Use N characters or fewer." message shows. Text that is already longer (older data) is
     * never cut: it can be kept or shortened, just not made longer.
     */
    maxLength: Int? = null,
    /** When true, Done is refused (error buzz, nothing saved, keyboard stays) and [onDoneBlocked] runs. */
    doneBlocked: Boolean = false,
    onDoneBlocked: (() -> Unit)? = null,
    /**
     * When false, no "Done" pill appears under the field (the keyboard's own Done key still
     * works), so focusing a field never shifts the layout. A [maxLength] counter then shows
     * inside the field instead.
     */
    showDone: Boolean = true
) {
    val p = LocalPalette.current
    val focusManager = LocalFocusManager.current
    val haptic = rememberHaptic()
    val requester = remember { BringIntoViewRequester() }
    var focused by remember { mutableStateOf(false) }
    var savedFlash by remember { mutableStateOf(false) }
    // True after typed/pasted text hit the limit and was trimmed; shows the red limit message.
    var limitHit by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val imeBottom = WindowInsets.ime.getBottom(density)

    // Keep the whole field (and its Done button) visible whenever the keyboard moves.
    LaunchedEffect(focused, imeBottom) {
        if (focused) {
            delay(120)
            requester.bringIntoView()
        }
    }
    LaunchedEffect(savedFlash) {
        if (savedFlash) {
            delay(1700)
            savedFlash = false
        }
    }
    // Typing or pressing Enter in a multi-line field grows it; keep the line with the cursor visible
    // above the keyboard instead of letting it slide underneath.
    val fieldRequester = remember { BringIntoViewRequester() }
    var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var tfv by remember { mutableStateOf(TextFieldValue(value)) }
    if (tfv.text != value) tfv = TextFieldValue(value, tfv.selection)
    LaunchedEffect(tfv.text, tfv.selection, textLayout) {
        val layout = textLayout
        if (focused && !singleLine && layout != null) {
            delay(30)
            val at = tfv.selection.end.coerceIn(0, layout.layoutInput.text.length)
            val cursor = layout.getCursorRect(at)
            fieldRequester.bringIntoView(
                Rect(0f, cursor.top, layout.size.width.toFloat(), cursor.bottom + with(density) { 12.dp.toPx() })
            )
        }
    }

    val finish: () -> Unit = finish@{
        if ((doneRequiresText && value.isBlank()) || doneBlocked) {
            haptic(Haptic.ERROR)
            onDoneBlocked?.invoke()
            return@finish
        }
        onCommit?.invoke()
        if (onCommit != null) savedFlash = true
        haptic(Haptic.CONFIRM)
        focusManager.clearFocus()
        onDone?.invoke()
    }

    Column(modifier.bringIntoViewRequester(requester)) {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(p.insetSurface)
                .hairlineBorder(RoundedCornerShape(24.dp), active = focused)
                .padding(horizontal = 16.dp, vertical = 11.dp)
        ) {
            BasicTextField(
                value = tfv,
                onValueChange = { nv ->
                    val v = nv.text
                    tfv = nv
                    if (maxLength == null || v.length <= maxLength || v.length <= value.length) {
                        if (maxLength == null || v.length < maxLength) limitHit = false
                        onChange(v)
                    } else {
                        // Too long: keep what fits, drop the rest of the inserted text, and say so.
                        limitHit = true
                        haptic(Haptic.ERROR)
                        if (value.length <= maxLength) onChange(trimInsertToLimit(value, v, maxLength))
                    }
                },
                singleLine = singleLine,
                minLines = minLines,
                maxLines = if (singleLine) 1 else 10,
                textStyle = TextStyle(fontFamily = AppFont, color = p.text, fontSize = 15.sp, lineHeight = AppLineHeight, lineHeightStyle = AppLineHeightStyle),
                cursorBrush = SolidColor(p.text),
                keyboardOptions = KeyboardOptions(
                    keyboardType = keyboardType,
                    capitalization = capitalization,
                    imeAction = if (singleLine) ImeAction.Done else ImeAction.Default
                ),
                keyboardActions = KeyboardActions(onDone = { finish() }),
                onTextLayout = { textLayout = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .bringIntoViewRequester(fieldRequester)
                    .onFocusChanged { state ->
                        if (focused && !state.isFocused) onCommit?.invoke()
                        if (!state.isFocused) limitHit = false
                        focused = state.isFocused
                    },
                decorationBox = { inner ->
                    Box {
                        if (value.isEmpty()) {
                            Text(placeholder, color = p.faint, fontSize = 15.sp)
                        }
                        inner()
                    }
                }
            )
            if (!showDone && maxLength != null && focused) {
                Text(
                    "${value.length}/$maxLength",
                    color = if (limitHit || value.length > maxLength) p.red else p.faint,
                    fontSize = 12.sp,
                    modifier = Modifier.align(Alignment.CenterEnd)
                )
            }
        }
        AnimatedVisibility(visible = showDone && (focused || savedFlash)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (maxLength != null) {
                    Text(
                        if (limitHit) "Use $maxLength characters or fewer." else "${value.length}/$maxLength",
                        color = if (limitHit || value.length > maxLength) p.red else p.faint,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 4.dp)
                    )
                }
                if (savedFlash && onCommit != null) {
                    Text(
                        "Saved", color = p.green, fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(end = 6.dp)
                    )
                }
                Text(
                    "Done", color = p.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(p.insetSurface)
                        .hairlineBorder(RoundedCornerShape(50))
                        .pressable { finish() }
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
        }
    }
}

/**
 * A field that saves itself: after a short pause in typing, when focus leaves it, when the
 * card or page holding it closes, and when the app goes to the background. Done just
 * dismisses the keyboard and confirms; it is never the only way the text gets saved.
 */
@Composable
fun AutosaveField(
    saved: String,
    onSave: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    minLines: Int = 2,
    onText: (String) -> Unit = {},
    singleLine: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    /** When true, empty / whitespace-only text is never saved and Done ignores it. */
    requireText: Boolean = false,
    /** Called after Done saved valid text and dismissed the keyboard. */
    onDone: (() -> Unit)? = null
) {
    var text by remember(saved) { mutableStateOf(saved) }
    val textNow by rememberUpdatedState(text)
    val savedNow by rememberUpdatedState(saved)
    val save by rememberUpdatedState(onSave)
    // Last value handed to onSave since `saved` last changed, so Done + collapse never writes twice.
    val sent = remember { arrayOfNulls<String>(1) }
    LaunchedEffect(saved) { sent[0] = null }
    val flush = {
        val t = textNow
        if (t != savedNow && t != sent[0] && !(requireText && t.isBlank())) {
            sent[0] = t
            save(t)
        }
    }

    LaunchedEffect(text) {
        if (text != saved) {
            delay(600)
            flush()
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            flush()
        }
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) flush()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    IosField(
        value = text, onChange = { text = it; onText(it) }, placeholder = placeholder,
        modifier = modifier, singleLine = singleLine, minLines = minLines,
        keyboardType = keyboardType, onCommit = { flush() },
        doneRequiresText = requireText, onDone = onDone
    )
}

/**
 * Set by a card when a check-in replaces its task with a new title, so the task editor on that same card
 * never writes its older text back over it (the card can leave composition before the editor sees the new task).
 */
class TaskEditGuard {
    @Volatile var discard = false
}

/** The editor commits or finishes only for text the person typed, and never after a check-in replaced the task. */
internal fun shouldCommitTaskEdit(touched: Boolean, discarded: Boolean): Boolean = touched && !discarded

/**
 * The task editor: a one-line **Title** (required, at most [TASK_TITLE_MAX] characters, with a live
 * counter) and optional multi-line **Details**. The task itself autosaves while editing, but the
 * activity log is committed once when the user presses Done or closes the editor. A title is
 * required. [onSave] and [onText] get title and details as one text (see composeTask).
 */
@Composable
fun TaskFields(
    savedTitle: String,
    savedDetails: String,
    onSave: (String) -> Unit,
    modifier: Modifier = Modifier,
    onText: (String) -> Unit = {},
    /** Called after Done in the Details field when there is a title. */
    onDone: (() -> Unit)? = null,
    /** Called once the editing session is finished, after the final autosave is queued. */
    onFinish: ((String) -> Unit)? = null,
    /** Shared with the card's check-in dialogs; see [TaskEditGuard]. */
    guard: TaskEditGuard? = null
) {
    val p = LocalPalette.current
    var title by remember { mutableStateOf(savedTitle) }
    var details by remember { mutableStateOf(savedDetails) }
    // Set when Done is pressed without a real title, so the "add a title" message shows even with no details.
    var nudge by remember { mutableStateOf(false) }
    val titleNow by rememberUpdatedState(title)
    val detailsNow by rememberUpdatedState(details)
    val savedTitleNow by rememberUpdatedState(savedTitle)
    val savedDetailsNow by rememberUpdatedState(savedDetails)
    val save by rememberUpdatedState(onSave)
    // Last text handed to onSave since the saved task last changed, so Done + collapse never writes twice.
    val sent = remember { arrayOfNulls<String>(1) }
    // True once the person has typed in a field since the task last changed from outside. Without it, a
    // card that leaves composition right after a check-in would save its stale text over the new task.
    val touched = remember { booleanArrayOf(false) }
    LaunchedEffect(savedTitle, savedDetails) {
        sent[0] = null
        // The task changed from outside (New task, Undo, cancelled check-in): show it. A save of
        // what was just typed leaves the fields alone, so the cursor never jumps.
        if (titleNow.trim() != savedTitle.trim() || detailsNow.trim() != savedDetails.trim()) {
            title = savedTitle
            details = savedDetails
            touched[0] = false
        }
        guard?.discard = false
    }
    val flush = {
        val t = titleNow.trim()
        val d = detailsNow.trim()
        if (shouldCommitTaskEdit(touched[0], guard?.discard == true) && t.isNotEmpty() && (t != savedTitleNow.trim() || d != savedDetailsNow.trim())) {
            val text = composeTask(t, d)
            if (text != sent[0]) {
                sent[0] = text
                save(text)
            }
        }
    }

    LaunchedEffect(title, details) {
        if (title.trim() != savedTitle.trim() || details.trim() != savedDetails.trim()) {
            delay(600)
            flush()
        }
    }
    val finish by rememberUpdatedState(onFinish)
    DisposableEffect(Unit) {
        onDispose {
            flush()
            if (shouldCommitTaskEdit(touched[0], guard?.discard == true)) {
                finish?.invoke(composeTask(titleNow.trim(), detailsNow.trim()))
            }
        }
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) flush()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    Column(modifier) {
        IosField(
            value = title,
            onChange = { title = it; touched[0] = true; if (it.isNotBlank()) nudge = false; onText(composeTask(it, details)) },
            placeholder = "Task title",
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            onCommit = { flush() },
            maxLength = TASK_TITLE_MAX,
            // Same Done rules as under Details: needs a real title, saves both, closes the card.
            doneRequiresText = true,
            onDoneBlocked = { nudge = true },
            onDone = {
                if (titleNow.isNotBlank()) {
                    flush()
                    finish?.invoke(composeTask(titleNow.trim(), detailsNow.trim()))
                    onDone?.invoke()
                }
            }
        )
        Spacer(Modifier.height(8.dp))
        IosField(
            value = details,
            onChange = { details = it; touched[0] = true; onText(composeTask(title, it)) },
            placeholder = "Details (optional)",
            modifier = Modifier.fillMaxWidth(),
            singleLine = false,
            minLines = 2,
            onCommit = { flush() },
            doneBlocked = title.isBlank(),
            onDoneBlocked = { nudge = true },
            onDone = {
                if (titleNow.isNotBlank()) {
                    flush()
                    finish?.invoke(composeTask(titleNow.trim(), detailsNow.trim()))
                    onDone?.invoke()
                }
            }
        )
        if (title.isBlank() && (details.isNotBlank() || nudge)) {
            Spacer(Modifier.height(4.dp))
            Text("Add a title to save this task.", color = p.red, fontSize = 12.sp)
        }
    }
}

/** The green iOS-style switch. */
@Composable
fun IosSwitch(checked: Boolean, onChange: ((Boolean) -> Unit)?, enabled: Boolean = true) {
    val p = LocalPalette.current
    Switch(
        checked = checked,
        onCheckedChange = onChange,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = p.green,
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = Color.White,
            uncheckedTrackColor = if (p.dark) Color(0xFF39393D) else Color(0xFFD1D1D6),
            uncheckedBorderColor = Color.Transparent,
            disabledCheckedThumbColor = Color.White,
            disabledCheckedTrackColor = p.green.copy(alpha = 0.4f),
            disabledCheckedBorderColor = Color.Transparent,
            disabledUncheckedThumbColor = Color.White,
            disabledUncheckedTrackColor = p.cardHigh,
            disabledUncheckedBorderColor = Color.Transparent
        )
    )
}

/** Capsule segmented control: one glass-style thumb that springs between options (matches the nav pill). */
@Composable
fun <T> Segmented(
    items: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 34.dp,
    optionDescription: ((T) -> String)? = null,
    label: @Composable (item: T, selected: Boolean) -> Unit
) {
    val p = LocalPalette.current
    val index = items.indexOf(selected).coerceAtLeast(0)
    BoxWithConstraints(
        modifier
            .clip(CircleShape)
            .background(p.insetSurface)
            .hairlineBorder(CircleShape)
            .padding(3.dp)
    ) {
        val segment = maxWidth / items.size
        // Gooey thumb: the edge in the direction of travel springs ahead (with a bounce), the other edge
        // follows more slowly, so the thumb stretches toward the new option and then pulls itself together.
        val dirHolder = remember { intArrayOf(index, 1) }
        if (index != dirHolder[0]) {
            dirHolder[1] = if (index > dirHolder[0]) 1 else -1
            dirHolder[0] = index
        }
        val goingRight = dirHolder[1] > 0
        val lead = pSpring<Dp>(dampingRatio = LeadDamping, stiffness = LeadStiffness)
        val trail = pSpring<Dp>(dampingRatio = TrailDamping, stiffness = TrailStiffness)
        val leftEdge by animateDpAsState(segment * index, if (goingRight) trail else lead, label = "segmentLeft")
        val rightEdge by animateDpAsState(segment * (index + 1), if (goingRight) lead else trail, label = "segmentRight")
        // Same liquid-glass pill as the nav bar, a little stronger because it rests on a flat track.
        Box(
            Modifier
                .offset(x = leftEdge)
                .width((rightEdge - leftEdge).coerceAtLeast(0.dp))
                .height(height)
                .drawBehind {
                    val rest = segment.toPx()
                    val elong = if (rest > 0f) ((size.width - rest) / rest).coerceAtLeast(0f) else 0f
                    drawGlassPill(
                        cx = size.width / 2f, slotW = size.width,
                        bulge = 0f, stretch = 0f, dir = if (goingRight) 1f else -1f, alpha = 1f,
                        base = Color.White, dark = p.dark,
                        insetXDp = 0.dp, insetYDp = 0.dp,
                        strength = if (p.dark) 2.4f else 2.0f,
                        squash = (elong * 0.5f).coerceIn(0f, 0.15f)
                    )
                }
        )
        Row(Modifier.fillMaxWidth()) {
            items.forEach { item ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(height)
                        .then(
                            if (optionDescription == null) Modifier.silentTap { onSelect(item) }
                            else Modifier.pressable(Role.Button) { onSelect(item) }
                                .semantics {
                                    this.selected = item == selected
                                    contentDescription = optionDescription(item)
                                }
                        ),
                    contentAlignment = Alignment.Center
                ) { label(item, item == selected) }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Frosted bottom sheet
// ---------------------------------------------------------------------------------------------

/**
 * How many [GlassSheet]s are on screen, wherever they are composed (a sheet opened from Settings is not in
 * the view model's sheet list). The floating tab bar hides while this is above zero, so it never covers a sheet.
 */
object OpenSheets {
    var count by mutableStateOf(0)
}

@Composable
fun GlassSheet(
    onDismiss: () -> Unit,
    scrimAlpha: Float = glassScrim(),
    content: @Composable ColumnScope.(close: () -> Unit) -> Unit
) {
    val p = LocalPalette.current
    DisposableEffect(Unit) {
        OpenSheets.count++
        onDispose { OpenSheets.count-- }
    }
    val dismiss by rememberUpdatedState(onDismiss)
    var visible by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val close: () -> Unit = {
        if (!closing) {
            closing = true
            visible = false
            scope.launch {
                delay(150)
                dismiss()
            }
        }
    }

    // Taps on the dark area are ignored until the sheet has finished sliding in, so the second tap of
    // a double tap does not close the sheet that the first tap just opened.
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        visible = true
        delay(220)
        ready = true
    }
    BackHandler(enabled = !closing) { close() }

    val topShape = RoundedCornerShape(topStart = AppCardCorner, topEnd = AppCardCorner)
    val canBlur = android.os.Build.VERSION.SDK_INT >= 31 && !PowerSave.on
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(pTween(120)),
            exit = fadeOut(pTween(110))
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = scrimAlpha))
                    .silentTap { if (ready) close() }
            )
        }
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            val maxSheetHeight = maxHeight * 0.92f
            AnimatedVisibility(
                visible = visible,
                enter = slideInVertically(pTween(180)) { it },
                exit = slideOutVertically(pTween(150)) { it }
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxSheetHeight)
                        .clip(topShape)
                        .then(if (canBlur) Modifier else Modifier.background(p.sheetSurface).hairlineBorder(topShape))
                        .silentTap { }
                ) {
                    // Live-blurred glass behind everything in the sheet.
                    if (canBlur) BlurPanel(Modifier.matchParentSize(), topCorner = AppCardCorner)
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .imePadding()
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(26.dp)
                                .pointerInput(Unit) {
                                    var total = 0f
                                    detectVerticalDragGestures(
                                        onDragStart = { total = 0f },
                                        onDragEnd = { if (total > 80f) close() },
                                        onDragCancel = { },
                                        onVerticalDrag = { change, amount ->
                                            change.consume()
                                            total += amount
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                Modifier
                                    .width(34.dp)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(p.faint)
                            )
                        }
                        content(close)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Drawn glyphs (no icon library needed)
// ---------------------------------------------------------------------------------------------

@Composable
fun SunGlyph(color: Color, size: Dp = 20.dp) {
    Canvas(Modifier.size(size)) {
        val c = center
        val r = this.size.minDimension * 0.2f
        val w = this.size.minDimension * 0.085f
        drawCircle(color, radius = r, center = c, style = Stroke(width = w))
        for (i in 0 until 8) {
            val a = Math.toRadians(i * 45.0)
            val dx = cos(a).toFloat()
            val dy = sin(a).toFloat()
            drawLine(
                color,
                c + Offset(dx * r * 1.65f, dy * r * 1.65f),
                c + Offset(dx * r * 2.3f, dy * r * 2.3f),
                strokeWidth = w,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
fun MoonGlyph(color: Color, size: Dp = 20.dp) {
    Canvas(Modifier.size(size)) {
        val c = center
        val r = this.size.minDimension * 0.38f
        val whole = Path().apply { addOval(Rect(c, r)) }
        val bite = Path().apply { addOval(Rect(c + Offset(r * 0.6f, -r * 0.5f), r * 0.85f)) }
        drawPath(Path.combine(PathOperation.Difference, whole, bite), color)
    }
}

/** Circle split into a hollow and a filled half: follow the phone's light/dark setting (Auto). */
@Composable
fun AutoGlyph(color: Color, size: Dp = 20.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension
        val r = s * 0.37f
        val c = center
        drawCircle(color, radius = r, center = c, style = Stroke(width = s * 0.09f))
        drawArc(
            color = color, startAngle = -90f, sweepAngle = 180f, useCenter = true,
            topLeft = Offset(c.x - r, c.y - r), size = Size(r * 2f, r * 2f)
        )
    }
}

/** Counter-clockwise arrow: reset / undo. An open ring with a filled triangular head on the upper-left end. */
@Composable
fun UndoGlyph(color: Color, size: Dp = 16.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension
        val w = s * 0.10f
        val r = s * 0.33f
        val cx = s / 2f
        val cy = s / 2f
        // Ring: starts under the head (222 deg) and runs clockwise to 128 deg, leaving a gap on the left.
        drawArc(
            color = color, startAngle = 222f, sweepAngle = 266f, useCenter = false,
            topLeft = Offset(cx - r, cy - r),
            size = androidx.compose.ui.geometry.Size(r * 2f, r * 2f),
            style = Stroke(width = w, cap = StrokeCap.Round)
        )
        // Head: base across the ring, tip pointing the way the ring turns (counter-clockwise).
        val th = Math.toRadians(222.0)
        val px = cx + r * Math.cos(th).toFloat()
        val py = cy + r * Math.sin(th).toFloat()
        val nx = Math.cos(th).toFloat()          // radial direction
        val ny = Math.sin(th).toFloat()
        val dx = Math.sin(th).toFloat()          // counter-clockwise tangent
        val dy = -Math.cos(th).toFloat()
        val hl = s * 0.22f
        val hw = s * 0.13f
        val head = Path().apply {
            moveTo(px + nx * hw, py + ny * hw)
            lineTo(px + dx * hl, py + dy * hl)
            lineTo(px - nx * hw, py - ny * hw)
            close()
        }
        drawPath(head, color)
        drawPath(head, color, style = Stroke(width = w * 0.35f, join = StrokeJoin.Round))
    }
}

@Composable
fun GripGlyph(color: Color, size: Dp = 22.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension
        val w = s * 0.09f
        for (i in 0 until 3) {
            val y = s * (0.3f + i * 0.2f)
            drawLine(color, Offset(s * 0.2f, y), Offset(s * 0.8f, y), strokeWidth = w, cap = StrokeCap.Round)
        }
    }
}

@Composable
fun ChevronGlyph(color: Color, size: Dp = 12.dp, rotation: Float = 0f) {
    Canvas(Modifier.size(size).rotate(rotation)) {
        val s = this.size.minDimension
        val w = s * 0.14f
        drawLine(color, Offset(s * 0.32f, s * 0.15f), Offset(s * 0.68f, s * 0.5f), strokeWidth = w, cap = StrokeCap.Round)
        drawLine(color, Offset(s * 0.68f, s * 0.5f), Offset(s * 0.32f, s * 0.85f), strokeWidth = w, cap = StrokeCap.Round)
    }
}

/** Notes icon (Tabler "notes"): rounded page with three text lines, the last one shorter. Leading icon of the task pill. */
@Composable
fun NotesGlyph(color: Color, size: Dp = 16.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension
        val w = s * 0.083f
        drawRoundRect(
            color, topLeft = Offset(s * 0.208f, s * 0.125f), size = Size(s * 0.583f, s * 0.75f),
            cornerRadius = CornerRadius(s * 0.083f), style = Stroke(w)
        )
        drawLine(color, Offset(s * 0.375f, s * 0.292f), Offset(s * 0.625f, s * 0.292f), strokeWidth = w, cap = StrokeCap.Round)
        drawLine(color, Offset(s * 0.375f, s * 0.458f), Offset(s * 0.625f, s * 0.458f), strokeWidth = w, cap = StrokeCap.Round)
        drawLine(color, Offset(s * 0.375f, s * 0.625f), Offset(s * 0.542f, s * 0.625f), strokeWidth = w, cap = StrokeCap.Round)
    }
}

/**
 * Linked rings: two overlapping circles, the left one lightly filled. Leading icon of the task pill when the
 * task was handed off from another account (replaces [NotesGlyph]; drawn a little larger so it reads apart).
 */
@Composable
fun HandoffGlyph(color: Color, size: Dp = 20.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension
        val u = s / 24f
        drawCircle(color.copy(alpha = 0.28f), radius = 6f * u, center = Offset(8.5f * u, 12f * u))
        drawCircle(color, radius = 6f * u, center = Offset(8.5f * u, 12f * u), style = Stroke(2f * u))
        drawCircle(color, radius = 6f * u, center = Offset(15.5f * u, 12f * u), style = Stroke(2f * u))
    }
}

/**
 * Collab icon: the linked rings with both rings lightly filled and the overlap solid, so it reads apart from
 * [HandoffGlyph] (only the left ring filled). Same 24-unit grid and ring positions as [HandoffGlyph].
 */
@Composable
fun CollabGlyph(color: Color, size: Dp = 20.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension
        val u = s / 24f
        val left = Offset(8.5f * u, 12f * u)
        val right = Offset(15.5f * u, 12f * u)
        val r = 6f * u
        drawCircle(color.copy(alpha = 0.28f), radius = r, center = left)
        drawCircle(color.copy(alpha = 0.28f), radius = r, center = right)
        val leftDisc = Path().apply {
            addOval(androidx.compose.ui.geometry.Rect(left, r))
        }
        clipPath(leftDisc) { drawCircle(color, radius = r, center = right) }
        drawCircle(color, radius = r, center = left, style = Stroke(2f * u))
        drawCircle(color, radius = r, center = right, style = Stroke(2f * u))
    }
}

/** Funnel filter icon: a wide mouth narrowing into a short stem. Clearly different from the reorder icon. */
@Composable
fun FilterGlyph(color: Color, size: Dp = 20.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension
        val path = Path().apply {
            moveTo(s * 0.14f, s * 0.2f)
            lineTo(s * 0.86f, s * 0.2f)
            lineTo(s * 0.58f, s * 0.52f)
            lineTo(s * 0.58f, s * 0.8f)
            lineTo(s * 0.42f, s * 0.7f)
            lineTo(s * 0.42f, s * 0.52f)
            close()
        }
        drawPath(
            path, color,
            style = Stroke(width = s * 0.09f, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
        )
    }
}

/** Reorder icon: two columns of three dots (the usual "drag handle"). Used for the Accounts reorder button. */
@Composable
fun DragHandleGlyph(color: Color, size: Dp = 18.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension
        val r = s * 0.075f
        for (col in 0..1) for (row in 0..2) {
            drawCircle(color, r, Offset(s * (0.36f + col * 0.28f), s * (0.24f + row * 0.26f)))
        }
    }
}
