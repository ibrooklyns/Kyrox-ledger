package com.kyrox.ledger

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

private val TrackHeight = 4.dp
private val ThumbSize = 28.dp
private val TouchHeight = 44.dp

/** Half-width of the area around the thumb that grabs a drag: 48dp wide in total. */
private val GrabHalfWidth = 24.dp

/** Detents per full sweep of a continuous slider (steps == 0): one soft click every 5 %. */
private const val CONTINUOUS_DETENTS = 20

/**
 * iOS Human Interface Guidelines slider: a thin 4dp rounded track, an accent-coloured fill up to the
 * thumb, and a 28dp white circular thumb with a soft drop shadow and hairline rim. The whole 44dp row
 * is the touch area, but only a touch that starts on the thumb (within [GrabHalfWidth]) drags it. A quick tap
 * elsewhere on the track jumps the thumb on release; a touch that moves or starts a page scroll changes nothing.
 *
 * Same contract as material3's Slider so call sites stay unchanged: [value] in [valueRange],
 * [steps] = number of stops BETWEEN the end points (0 = continuous), [onValueChange] while moving and
 * [onValueChangeFinished] when the finger lifts.
 *
 * Haptics (all gated by the app's single Haptics switch): a [Haptic.STEP] click every time the thumb
 * passes a stop (continuous sliders: every 5 %), a heavier [Haptic.MAJOR] click when it lands on a
 * multiple of [majorEvery] (0 = none), and a double [Haptic.EDGE] thud on reaching either end.
 */
@Composable
fun IosSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    enabled: Boolean = true,
    majorEvery: Float = 0f,
    /** A small tick drawn on the track at this value (e.g. the default). */
    markAt: Float? = null,
    onValueChangeFinished: (() -> Unit)? = null
) {
    val p = LocalPalette.current
    val density = LocalDensity.current
    val haptic = rememberHaptic()

    val start = valueRange.start
    val span = (valueRange.endInclusive - valueRange.start).takeIf { it > 0f } ?: 1f
    val detents = if (steps > 0) steps + 1 else CONTINUOUS_DETENTS

    val thumbPx = with(density) { ThumbSize.toPx() }
    val radius = thumbPx / 2f
    var widthPx by remember { mutableFloatStateOf(0f) }
    val travel = (widthPx - thumbPx).coerceAtLeast(1f)

    var dragging by remember { mutableStateOf(false) }
    var rawFrac by remember { mutableFloatStateOf(0f) }
    var lastDetent by remember { mutableIntStateOf(-1) }
    var lastEmitted by remember { mutableFloatStateOf(Float.NaN) }

    val currentValue by rememberUpdatedState(value)
    val onChange by rememberUpdatedState(onValueChange)
    val onFinished by rememberUpdatedState(onValueChangeFinished)

    fun fracOf(v: Float): Float = ((v - start) / span).coerceIn(0f, 1f)
    fun snapFrac(f: Float): Float =
        if (steps > 0) (f.coerceIn(0f, 1f) * (steps + 1)).roundToInt() / (steps + 1f) else f.coerceIn(0f, 1f)
    fun detentOf(f: Float): Int = (f.coerceIn(0f, 1f) * detents).roundToInt()

    /** Moves to [f] (0..1): reports the value and plays the detent haptic, only when something changed. */
    fun moveTo(f: Float) {
        val snapped = snapFrac(f)
        val v = start + snapped * span
        if (v == lastEmitted) return
        lastEmitted = v
        val d = detentOf(snapped)
        if (d != lastDetent) {
            lastDetent = d
            val major = majorEvery > 0f && run {
                val k = (v / majorEvery).roundToInt()
                abs(k * majorEvery - v) < 1e-3f * span
            }
            haptic(
                when {
                    d == 0 || d == detents -> Haptic.EDGE
                    major -> Haptic.MAJOR
                    else -> Haptic.STEP
                }
            )
        }
        onChange(v)
    }

    val shownTarget = if (dragging) snapFrac(rawFrac) else fracOf(value)
    val shown by animateFloatAsState(
        targetValue = shownTarget,
        // Continuous drags follow the finger 1:1; stepped drags glide between stops.
        animationSpec = if (dragging && steps == 0) snap<Float>()
        else pSpring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 1100f),
        label = "iosSlider"
    )

    val trackIdle = if (p.dark) Color(0x5C787880) else Color(0x33787880)
    val thumbX = (shown * travel).roundToInt()

    // Fresh lambdas for the long-lived gesture below (it is keyed on `enabled` only).
    val thumbXNow by rememberUpdatedState(thumbX)
    val beginGrab by rememberUpdatedState {
        dragging = true
        lastEmitted = Float.NaN
        lastDetent = detentOf(fracOf(currentValue))
        rawFrac = fracOf(currentValue)   // keep the thumb where it is: no jump under the finger
    }
    val applyDelta by rememberUpdatedState { delta: Float ->
        rawFrac = (rawFrac + delta / travel).coerceIn(0f, 1f)
        moveTo(rawFrac)
    }
    val tapTo by rememberUpdatedState { x: Float ->
        lastEmitted = Float.NaN
        lastDetent = detentOf(fracOf(currentValue))
        moveTo(((x - radius) / travel).coerceIn(0f, 1f))
        onFinished?.invoke()
    }
    val endGrab by rememberUpdatedState {
        dragging = false
        onFinished?.invoke()
    }
    val grabHalfPx = with(density) { GrabHalfWidth.toPx() }
    val slopPx = LocalViewConfiguration.current.touchSlop

    Box(
        modifier
            .fillMaxWidth()
            .height(TouchHeight)
            .alpha(if (enabled) 1f else 0.4f)
            .onSizeChanged { widthPx = it.width.toFloat() }
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(
                    currentValue.coerceIn(valueRange.start, valueRange.endInclusive), valueRange, steps.coerceAtLeast(0)
                )
                setProgress { target ->
                    if (!enabled) return@setProgress false
                    lastDetent = detentOf(fracOf(currentValue))
                    moveTo(fracOf(target))
                    onFinished?.invoke()
                    true
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val onThumb = abs(down.position.x - (thumbXNow + radius)) <= grabHalfPx
                    if (onThumb) {
                        // Grabbed the thumb: take the gesture so a parent's vertical scroll cannot steal it.
                        down.consume()
                        beginGrab()
                        var lastX = down.position.x
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            val dx = change.position.x - lastX
                            lastX = change.position.x
                            if (dx != 0f) {
                                change.consume()
                                applyDelta(dx)
                            }
                            if (change.changedToUp() || !change.pressed) {
                                change.consume()
                                break
                            }
                        }
                        endGrab()
                    } else {
                        // Not on the thumb: nothing is consumed, so the page can scroll. Only a clean tap
                        // (no movement, not taken by a parent) moves the thumb, and only on release.
                        var cancelled = false
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (change.isConsumed ||
                                (change.position - down.position).getDistance() > slopPx
                            ) cancelled = true
                            if (change.changedToUp()) {
                                if (!cancelled) tapTo(down.position.x)
                                break
                            }
                            if (!change.pressed) break
                        }
                    }
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        // Track + active fill.
        Box(
            Modifier
                .fillMaxWidth()
                .height(TrackHeight)
                .clip(RoundedCornerShape(50))
                .background(trackIdle)
        ) {
            Box(
                Modifier
                    .size(
                        width = with(density) { (thumbX + radius).toDp() },
                        height = TrackHeight
                    )
                    .background(p.accent)
            )
        }
        markAt?.let { m ->
            Box(
                Modifier
                    .offset { IntOffset((radius + fracOf(m) * travel - 1.dp.toPx()).roundToInt(), 0) }
                    .size(width = 2.dp, height = 10.dp)
                    .clip(RoundedCornerShape(50))
                    .background(p.faint)
            )
        }
        // Thumb.
        Box(
            Modifier
                .offset { IntOffset(thumbX, 0) }
                .size(ThumbSize)
                .shadow(
                    elevation = if (dragging) 5.dp else 3.dp,
                    shape = CircleShape,
                    ambientColor = Color(0x33000000),
                    spotColor = Color(0x40000000)
                )
                .clip(CircleShape)
                .background(Color.White)
                .border(0.5.dp, Color(0x1F000000), CircleShape)
        )
    }
}
