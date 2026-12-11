package com.kyrox.ledger

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The Prism skin of the Accounts tab's Up next card and its "none ready" strip: the Handoff gradient, the
 * approved Prism mark, a slow light wave and a breathing glow. Brand rule: NOTHING is ever drawn on top of the
 * mark (no text, letter, photo or label); the wave and glow are drawn behind it and the text column stays
 * clear of it.
 */
internal val PrismTop = Color(0xFF3D7BFF)
internal val PrismMid = Color(0xFF1A2A9C)
internal val PrismDeep = Color(0xFF0A1250)
internal val PrismLight = Color(0xFFBBD1FF)
internal val PrismNavy = Color(0xFF0A1250)
/** Quiet navy surface: sits in the dark UI like the account cards instead of shouting over it. */
internal val PrismSurface = Color(0xFF121830)
internal val PrismSurfaceTop = Color(0xFF171E38)
internal val PrismBorder = Color(0xFF2C3A6E)
internal val PrismChipBg = Color(0xFF232A45)
internal val PrismLabel = Color(0xFF8FA6F5)
internal val PrismMuted = Color(0xFF9A9AA0)
internal val PrismReadyDot = Color(0xFF7DFFA8)
private val PrismCoolDot = Color(0xFFFFC266)

/**
 * Per-theme colours of the Up next card. Dark and True black share the navy "Prism" look; Light gets a matching
 * light-navy gradient card with the same glow, edge light and wave (navy ink, navy Check in pill, the light mark).
 */
internal class PrismColors(
    val dark: Boolean,
    val surfaceTop: Color, val surfaceBottom: Color, val border: Color,
    val edgeLight: Color, val glow: Color, val glowAlpha: Float, val wave: Color, val waveAlpha: Float,
    val label: Color, val ink: Color, val muted: Color, val countText: Color, val accentText: Color,
    val ready: Color, val running: Color, val cooling: Color, val chipBg: Color,
    val buttonTop: Color, val buttonBottom: Color, val buttonText: Color, val buttonShadow: Color,
    val countdownBase: Color, val countdownFill: Color, val countdownText: Color
)

internal val DarkPrismColors = PrismColors(
    dark = true,
    surfaceTop = PrismSurfaceTop, surfaceBottom = PrismSurface, border = PrismBorder,
    edgeLight = PrismLight, glow = PrismLight, glowAlpha = 0.14f, wave = Color.White, waveAlpha = 0.06f,
    label = PrismLabel, ink = Color.White, muted = PrismMuted, countText = Color(0xFFC9CCD6), accentText = PrismLight,
    ready = PrismReadyDot, running = PrismLight, cooling = PrismCoolDot, chipBg = PrismChipBg,
    buttonTop = Color.White, buttonBottom = Color(0xFFE4ECFF), buttonText = PrismNavy, buttonShadow = PrismTop,
    countdownBase = Color.White, countdownFill = PrismLight, countdownText = PrismNavy
)

internal val LightPrismColors = PrismColors(
    dark = false,
    surfaceTop = Color(0xFFCFDCFF), surfaceBottom = Color(0xFFAEC2F6), border = Color(0xFF93ABEA),
    edgeLight = Color.White, glow = Color.White, glowAlpha = 0.65f, wave = Color.White, waveAlpha = 0.38f,
    label = Color(0xFF2A3FAE), ink = PrismNavy, muted = Color(0xFF45507A), countText = Color(0xFF28305A),
    accentText = Color(0xFF2F68F2),
    ready = Color(0xFF1E9B3C), running = Color(0xFF2F68F2), cooling = Color(0xFFD17A00), chipBg = Color(0x80FFFFFF),
    buttonTop = Color(0xFF2B45C4), buttonBottom = PrismMid, buttonText = Color.White, buttonShadow = PrismMid,
    countdownBase = PrismMid, countdownFill = Color(0xFF3366E6), countdownText = Color.White
)

/** The card colours for the current theme (Light vs Dark / True black). */
@Composable
internal fun prismColors(): PrismColors = if (LocalPalette.current.dark) DarkPrismColors else LightPrismColors

internal val PrismShape = RoundedCornerShape(24.dp)
private val PrismButtonShape = RoundedCornerShape(50)

/** Tabler "arrow-right" and "x" outlines for [SegGlyph] (the check mark is [CheckParts]). */
internal val ArrowParts = listOf("M5 12l14 0", "M13 18l6 -6", "M13 6l6 6")
internal val CloseParts = listOf("M18 6l-12 12", "M6 6l12 12")

/**
 * Card background: the Prism gradient, a soft breathing glow in the top-right corner and a diagonal light wave
 * that crosses the card every six seconds. Everything is drawn behind the card's content, so the mark and the
 * text always sit above it. With [animate] off (reduce motion) the card is still: gradient and a steady glow.
 */
@Composable
internal fun Modifier.prismSkin(animate: Boolean = true, shape: Shape = PrismShape): Modifier {
    // While a dialog, floating card or sheet is open the card behind it holds its pose: no per-frame redraws
    // behind the glass, and the live blur has nothing to follow. It resumes the moment the overlay closes.
    val running = OpenDialogs.count == 0 && OpenSheets.count == 0
    val inf = if (running) rememberInfiniteTransition(label = "prism-skin") else null
    val sweepAnim = inf?.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(6000, easing = LinearEasing)),
        label = "prism-sweep"
    )
    val glowAnim = inf?.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2500, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "prism-glow"
    )
    val held = remember { FloatArray(2) }
    val c = prismColors()
    return this
        .then(
            if (c.dark) Modifier else Modifier.shadow(
                10.dp, shape, ambientColor = PrismMid.copy(alpha = 0.20f), spotColor = PrismMid.copy(alpha = 0.26f)
            )
        )
        .clip(shape)
        .drawBehind {
            val w = size.width
            val h = size.height
            drawRect(Brush.verticalGradient(listOf(c.surfaceTop, c.surfaceBottom)))
            // Soft top-lit edge: a hairline highlight that fades out toward both sides.
            drawRect(
                Brush.horizontalGradient(listOf(Color.Transparent, c.edgeLight.copy(alpha = if (c.dark) 0.18f else 0.9f), Color.Transparent)),
                size = Size(w, 1.dp.toPx())
            )
            val sweep = sweepAnim?.value ?: held[0]
            val glow = glowAnim?.value ?: held[1]
            held[0] = sweep
            held[1] = glow
            val breathe = if (animate) glow else 0f
            val glowRadius = 105.dp.toPx() * (1f + 0.12f * breathe)
            val glowCentre = Offset(w - 35.dp.toPx(), 35.dp.toPx())
            drawCircle(
                Brush.radialGradient(
                    listOf(c.glow.copy(alpha = c.glowAlpha * (1f - 0.6f * breathe)), Color.Transparent),
                    center = glowCentre, radius = glowRadius
                ),
                radius = glowRadius, center = glowCentre
            )
            if (animate) {
                // The wave travels during the first 55% of each cycle and rests off the card for the rest.
                val t = (sweep / 0.55f).coerceIn(0f, 1f)
                val x = lerp(-1.2f, 1.2f, FastOutSlowInEasing.transform(t)) * w
                drawRect(
                    Brush.linearGradient(
                        listOf(Color.Transparent, c.wave.copy(alpha = c.waveAlpha), Color.Transparent),
                        start = Offset(x + w * 0.3f, 0f), end = Offset(x + w * 0.7f, h)
                    )
                )
            }
        }
        .border(if (c.dark) 0.5.dp else 1.dp, c.border, shape)
}

/**
 * The approved Prism mark artwork (prism_mark_color, unchanged), drawn as its two halves that drift gently
 * against each other. [slide] pushes the halves past each other (used when a check-in goes through).
 * Nothing may be placed over it.
 */
@Composable
internal fun PrismMark(height: Dp, slide: Boolean, animate: Boolean, modifier: Modifier = Modifier) {
    val bmp = ImageBitmap.imageResource(
        if (LocalPalette.current.dark) R.drawable.prism_mark_color else R.drawable.prism_mark_color_light
    )
    val inf = rememberInfiniteTransition(label = "prism-mark")
    val drift by inf.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(5000, easing = LinearEasing)),
        label = "prism-drift"
    )
    val slideFrac by animateFloatAsState(
        if (slide) 1f else 0f,
        tween(if (animate) 500 else 120, easing = FastOutSlowInEasing),
        label = "prism-slide"
    )
    Canvas(modifier.size(width = height * PRISM_MARK_RATIO, height = height)) {
        val wPx = size.width.roundToInt()
        val hPx = size.height.roundToInt()
        val amp = 1.5.dp.toPx()
        val turn = 2f * PI.toFloat()
        val left = if (animate) amp * (1f - cos(turn * drift)) else 0f
        val right = if (animate) amp * (1f - cos(turn * (drift + 0.5f))) else 0f
        val push = 12.dp.toPx() * slideFrac
        val half = size.width / 2f
        val tall = size.height * 3f
        clipRect(left = 0f, top = -tall, right = half, bottom = tall) {
            translate(top = left + push) { drawImage(bmp, dstSize = IntSize(wPx, hPx)) }
        }
        clipRect(left = half, top = -tall, right = size.width, bottom = tall) {
            translate(top = right - push) { drawImage(bmp, dstSize = IntSize(wPx, hPx)) }
        }
    }
}

/** Ready / running / cooling counts as three small glass chips with a state dot each. */
@Composable
internal fun PrismCountChips(ready: Int, running: Int, cooling: Int, modifier: Modifier = Modifier) {
    val c = prismColors()
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        PrismChip(c.ready, "$ready ready")
        PrismChip(c.running, "$running running")
        PrismChip(c.cooling, "$cooling cooling")
    }
}

/** Quiet counts for the Up next card: a hairline, then plain text with a coloured state dot each. */
@Composable
internal fun PrismCountLine(ready: Int, running: Int, cooling: Int, modifier: Modifier = Modifier) {
    val c = prismColors()
    Column(modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.label.copy(alpha = if (c.dark) 0.22f else 0.20f)))
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            PrismCount(c.ready, "$ready ready")
            PrismCount(c.running, "$running running")
            PrismCount(c.cooling, "$cooling cooling")
        }
    }
}

@Composable
private fun PrismCount(dot: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(dot))
        Spacer(Modifier.width(5.dp))
        Text(text, color = prismColors().countText, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun PrismChip(dot: Color, text: String) {
    Row(
        Modifier.clip(CircleShape).background(prismColors().chipBg).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(dot))
        Spacer(Modifier.width(6.dp))
        Text(text, color = prismColors().ink, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
    }
}

/** Check in on the Prism card: a white pill with navy text and an arrow. */
@Composable
internal fun PrismCheckInButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = prismColors()
    val haptic = rememberHaptic()
    // A double tap must not start two countdowns.
    val lastTap = remember { longArrayOf(-10_000L) }
    val source = remember { MutableInteractionSource() }
    Row(
        modifier
            .pressShrink(source)
            .height(44.dp)
            .shadow(6.dp, PrismButtonShape, ambientColor = c.buttonShadow.copy(alpha = 0.28f), spotColor = c.buttonShadow.copy(alpha = 0.28f))
            .clip(PrismButtonShape)
            .background(Brush.verticalGradient(listOf(if (c.dark) Color(0xFFE9E9EC) else c.buttonTop, c.buttonBottom)))
            .buttonRim(PrismButtonShape, if (c.dark) Color.White else androidx.compose.ui.graphics.lerp(c.buttonTop, Color.White, 0.45f))
            .clickable(interactionSource = source, indication = null, role = Role.Button) {
                val t = android.os.SystemClock.uptimeMillis()
                if (t - lastTap[0] >= 700L) {
                    lastTap[0] = t
                    haptic(Haptic.CONFIRM)
                    onClick()
                }
            }
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text, color = c.buttonText, fontSize = 15.sp, fontWeight = FontWeight.Medium,
            maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.width(7.dp))
        SegGlyph(c.buttonText, ArrowParts, 18.dp)
    }
}

/**
 * The same button while the countdown runs: it spreads across the row, a light-blue fill sweeps through it, and
 * the whole button is Cancel (an X). When the sweep ends it reads "Checked in" with a tick and no longer cancels.
 */
@Composable
internal fun PrismCountdownButton(
    progress: () -> Float,
    accountName: String,
    done: Boolean = false,
    onCancel: () -> Unit
) {
    val c = prismColors()
    val base = Modifier
        .fillMaxWidth()
        .height(44.dp)
        .clip(PrismButtonShape)
        .background(c.countdownBase)
        .drawBehind {
            val f = progress().coerceIn(0f, 1f)
            drawRect(c.countdownFill, size = Size(size.width * f, size.height))
        }
        .semantics { contentDescription = "Checking in $accountName. Cancel to stop." }
    Row(
        if (done) base else base.pressable(Role.Button, onCancel),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            if (done) "Checked in" else "Cancel", color = c.countdownText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, softWrap = false
        )
        Spacer(Modifier.width(7.dp))
        SegGlyph(c.countdownText, if (done) CheckParts else CloseParts, 18.dp)
    }
}


/**
 * "‹‹‹ swipe to skip ›››": three chevrons each side whose brightness ripples outward from the text, so the hint
 * reads as a wave pushing both ways. Still (and dim) with reduce motion or power save.
 */
@Composable
internal fun PrismSwipeHint(animate: Boolean, modifier: Modifier = Modifier) {
    val inf = rememberInfiniteTransition(label = "swipe-hint")
    val t by inf.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1600, easing = LinearEasing)),
        label = "swipe-hint-wave"
    )
    val moving = animate && !PowerSave.on
    val muted = prismColors().muted
    Row(modifier, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        for (i in 1 downTo 0) WaveChevron("\u2039", i * 0.18f, -1f, moving, muted) { t }
        Spacer(Modifier.width(5.dp))
        Text("swipe to skip", color = muted, fontSize = 11.sp, maxLines = 1, softWrap = false)
        Spacer(Modifier.width(5.dp))
        for (i in 0..1) WaveChevron("\u203a", i * 0.18f, 1f, moving, muted) { t }
    }
}

@Composable
private fun WaveChevron(glyph: String, delay: Float, dir: Float, moving: Boolean, tint: Color, time: () -> Float) {
    Text(
        glyph, color = tint, fontSize = 14.sp, maxLines = 1, softWrap = false,
        modifier = Modifier.graphicsLayer {
            if (moving) {
                val v = (sin(2f * PI.toFloat() * (time() - delay)) + 1f) / 2f
                alpha = 0.2f + 0.8f * v
                translationX = dir * 2.dp.toPx() * v
            } else {
                alpha = 0.55f
            }
        }
    )
}
