package com.kyrox.ledger

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs

// =============================================================================================
// Sliding glass pill for the bottom nav bar.
//
// Ideas borrowed from a WebGL "liquid glass" navbar:
//   * the selection indicator is ONE pill that springs between tabs (it does not snap),
//   * press and hold inflates it into a bubble; drag it onto another tab and release to switch,
//   * speed stretches it and lays a streak on its trailing edge,
//   * the rim is lit from the top (gradients, so there is no point-singularity at the centre),
//   * the label colour follows the pill while it travels,
//   * Animator duration scale = 0 (the system "remove animations" switch) makes it jump instead.
// All animation state is Animatable / state read in the DRAW phase, so a frame of motion
// redraws the pill and nothing else.
// =============================================================================================

/** Tabs the pill can sit on, left to right. The round centre Prompt board button has its own look. */
internal val PillTabs = listOf(MainTab.ACCOUNTS, MainTab.LEDGER, MainTab.PROJECTS, MainTab.SETTINGS)

private fun pillSpring() = pSpring<Float>(dampingRatio = 0.7f, stiffness = 340f)

/** True when the user turned system animations off (Developer options / Remove animations). */
internal fun motionReduced(context: Context): Boolean = PowerSave.on || systemMotionReduced(context)

/** Only the system switch, without power save. */
internal fun systemMotionReduced(context: Context): Boolean = try {
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
} catch (_: Exception) {
    false
}

@Stable
internal class GlassPillState(
    private val scope: CoroutineScope,
    private val reduced: () -> Boolean
) {
    /** Slot of each tab in the coordinate space of the row that holds them. */
    val bounds = mutableStateMapOf<MainTab, Rect>()

    /**
     * Left and right EDGE of the pill, px, in the same space as [bounds]. They are animated separately: the
     * leading edge springs ahead with a bounce, the trailing edge follows more slowly, so the pill stretches
     * toward the new tab like a droplet and then pulls itself together.
     */
    val left = Animatable(0f)
    val right = Animatable(0f)

    var pressed by mutableStateOf(false)
    var dragVel by mutableFloatStateOf(0f)
    var dragDir by mutableFloatStateOf(1f)

    /** The tab the pill is heading for (or resting on). */
    var target: MainTab? = null
        private set

    private var placed = false

    val centerX: Float get() = (left.value + right.value) / 2f
    val width: Float get() = right.value - left.value

    /** How much wider than its slot the pill is right now, 0 at rest (drives squash and the streak). */
    fun elongation(): Float {
        val tw = target?.let { bounds[it]?.width } ?: return 0f
        if (tw <= 0f) return 0f
        return ((width - tw) / tw).coerceAtLeast(0f)
    }

    fun report(tab: MainTab, r: Rect) {
        if (bounds[tab] != r) bounds[tab] = r
    }

    fun centerOf(tab: MainTab): Float? = bounds[tab]?.center?.x

    fun tabAt(px: Float): MainTab? =
        PillTabs.firstOrNull { t -> bounds[t]?.let { px >= it.left && px <= it.right } == true }

    fun nearestTab(px: Float): MainTab? =
        PillTabs.filter { bounds[it] != null }.minByOrNull { abs((centerOf(it) ?: 0f) - px) }

    /**
     * Spring to [tab]. The first call, and any call under reduced motion, jumps.
     * [velocity] is the finger's horizontal speed in px/s at release, so the pill carries the throw
     * instead of starting from a standstill ([dragTo] uses snapTo, which zeroes the animation velocity).
     * When null, each edge keeps whatever velocity it already has, so a re-aim mid-flight (the selection
     * change that follows a release) does not kill the momentum.
     */
    fun moveTo(tab: MainTab, velocity: Float? = null) {
        val b = bounds[tab] ?: return
        target = tab
        val tl = b.left
        val tr = b.right
        scope.launch {
            if (!placed || reduced()) {
                placed = true
                left.snapTo(tl)
                right.snapTo(tr)
            } else {
                val goingRight = (tl + tr) / 2f >= centerX
                dragDir = if (goingRight) 1f else -1f
                val lead = pSpring<Float>(dampingRatio = LeadDamping, stiffness = LeadStiffness)
                val trail = pSpring<Float>(dampingRatio = TrailDamping, stiffness = TrailStiffness)
                launch { left.animateTo(tl, if (goingRight) trail else lead, velocity ?: left.velocity) }
                right.animateTo(tr, if (goingRight) lead else trail, velocity ?: right.velocity)
            }
        }
    }

    /** Pill follows the finger directly while dragging (its width stays the slot width). */
    fun dragTo(px: Float) {
        val bw = target?.let { bounds[it]?.width } ?: width
        scope.launch {
            left.snapTo(px - bw / 2f)
            right.snapTo(px + bw / 2f)
        }
    }
}

// Leading edge: quick and a little bouncy. Trailing edge: softer, so it lags and the pill stretches.
internal const val LeadDamping = 0.62f
internal const val LeadStiffness = 420f
internal const val TrailDamping = 0.86f
internal const val TrailStiffness = 190f

/**
 * Geometry of the pill inside a canvas [canvasH] tall: left, top, width, height, corner radius (px).
 * Shared by the drawing code and the refraction lens so both always agree. [squash] flattens the pill
 * while it is stretched between tabs.
 */
internal fun pillShape(
    cx: Float, slotW: Float, canvasH: Float,
    insetX: Float, insetY: Float,
    bulge: Float, stretch: Float, squash: Float,
    out: FloatArray = FloatArray(5)
): FloatArray {
    val baseW = (slotW - insetX * 2f).coerceAtLeast(0f)
    val baseH = canvasH - insetY * 2f
    val sx = 1f + bulge * 0.12f + stretch
    val sy = (1f + bulge * 0.40f - (stretch + squash) * 0.6f).coerceAtLeast(0.3f)
    val w = baseW * sx
    val h = baseH * sy
    out[0] = cx - w / 2f
    out[1] = (canvasH - h) / 2f
    out[2] = w
    out[3] = h
    out[4] = minOf(w, h) / 2f
    return out
}

/**
 * Tap, or press-hold-and-drag, over the four pill tabs. Must be applied to the same layout node
 * (same padding) whose children report their [GlassPillState.bounds].
 */
@Composable
internal fun Modifier.glassPillGestures(
    state: GlassPillState,
    restTab: MainTab,
    onSelect: (MainTab) -> Unit,
    onCross: () -> Unit,
    onTap: () -> Unit = {}
): Modifier {
    val slop = LocalViewConfiguration.current.touchSlop
    val onSelectNow by rememberUpdatedState(onSelect)
    val onCrossNow by rememberUpdatedState(onCross)
    val onTapNow by rememberUpdatedState(onTap)
    val restNow by rememberUpdatedState(restTab)
    return this.pointerInput(state) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val pressedTab = state.tabAt(down.position.x) ?: return@awaitEachGesture

            state.pressed = true
            state.moveTo(pressedTab)

            var current = pressedTab
            var finalTab = pressedTab
            var moved = false
            var committed = false
            var lastX = down.position.x
            var vel = 0f
            val tracker = VelocityTracker()
            tracker.addPosition(down.uptimeMillis, down.position)
            val startCenter = state.centerOf(pressedTab) ?: down.position.x
            val lo = state.centerOf(PillTabs.first()) ?: startCenter
            val hi = state.centerOf(PillTabs.last()) ?: startCenter

            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) {
                        committed = true
                        break
                    }
                    tracker.addPosition(change.uptimeMillis, change.position)
                    val dx = change.position.x - down.position.x
                    if (!moved && abs(dx) > slop) moved = true
                    if (moved) {
                        val c = if (lo <= hi) (startCenter + dx).coerceIn(lo, hi) else startCenter + dx
                        state.dragTo(c)
                        val n = state.nearestTab(c)
                        if (n != null) {
                            finalTab = n
                            if (n != current) {
                                current = n
                                onCrossNow()
                            }
                        }
                    }
                    // Smoothed velocity, so tiny jitters do not flicker the stretch.
                    val raw = change.position.x - lastX
                    lastX = change.position.x
                    vel = vel * 0.75f + raw * 0.25f
                    state.dragVel = if (moved) vel else 0f
                    if (abs(vel) > 0.5f) state.dragDir = if (vel > 0f) 1f else -1f
                    change.consume()
                }
            } finally {
                state.pressed = false
                state.dragVel = 0f
            }

            if (committed) {
                // Only a real drag carries momentum; a plain tap springs from rest as before.
                val throwV = if (moved) tracker.calculateVelocity().x else 0f
                state.moveTo(finalTab, throwV)
                // A plain tap is the same "I chose this" moment as every other button in the app. After a drag
                // the crossings already clicked, so a second click on release would double up.
                if (!moved) onTapNow()
                onSelectNow(finalTab)
            } else {
                state.moveTo(restNow)
            }
        }
    }
}

/**
 * Draws the pill centred on [cx] inside a canvas as tall as the bar. [bulge] 0..1 is the press
 * bubble, [stretch] 0..0.2 comes from drag speed, [dir] is the drag direction, [alpha] fades the
 * whole thing (used while the Prompt board tab is selected).
 *
 * The bubble is drawn outside the bar's clip on purpose, so its rim is never cut off.
 */
internal fun DrawScope.drawGlassPill(
    cx: Float,
    slotW: Float,
    bulge: Float,
    stretch: Float,
    dir: Float,
    alpha: Float,
    base: Color,
    dark: Boolean = true,
    /** Gap between the slot and the pill. The nav bar uses 3dp / 4dp; a control that fills its slot passes 0. */
    insetXDp: Dp = 3.dp,
    insetYDp: Dp = 4.dp,
    /** 1 = the nav bar's pill over a blurred bar. More than 1 for a pill resting on a flat surface (segmented control). */
    strength: Float = 1f,
    /** 0..0.15: flattens the pill while it is stretched between two tabs (jelly motion). */
    squash: Float = 0f
) {
    if (alpha <= 0.01f || slotW <= 0f) return
    // The pill is its tab's slot, inset at the sides and top and bottom.
    val g = pillShape(cx, slotW, size.height, insetXDp.toPx(), insetYDp.toPx(), bulge, stretch, squash)
    val left = g[0]
    val top = g[1]
    val w = g[2]
    val h = g[3]
    val r = g[4]

    if (!dark) {
        drawLightGlass(left, top, w, h, r, bulge, alpha, strength)
        return
    }

    drawDarkGlass(left, top, w, h, r, bulge, stretch, squash, dir, alpha, strength)
}

/**
 * Light theme: "clear glass". White rim, gloss and lens vanish on a pale bar, and a dark tint reads as a
 * flat grey disc, so the pill is built from depth instead: a soft shadow under it, a thin dark outer edge,
 * a barely-there white body with a brighter centre, a darker inner edge toward the bottom, and a bright
 * inner rim. No tint. Shadows are stacked translucent shapes, so nothing needs a blur API.
 */
private fun DrawScope.drawLightGlass(
    left: Float, top: Float, w: Float, h: Float, r: Float, bulge: Float, alpha: Float, strength: Float = 1f
) {
    val ink = Color(0xFF141428)
    val corner = CornerRadius(r, r)
    // On a flat grey surface (segmented control) clear glass vanishes: lay a mostly opaque white body first.
    val solid = ((strength - 1f) * 0.6f).coerceIn(0f, 0.9f)
    val depth = strength.coerceAtMost(2f)
    if (solid > 0f) {
        drawRoundRect(
            color = Color.White.copy(alpha = solid * alpha),
            topLeft = Offset(left, top), size = Size(w, h), cornerRadius = corner
        )
    }

    // 1. Soft shadow below: five growing layers, each faint, so it fades out like a blur.
    for (i in 0 until 5) {
        val grow = i * 1.3.dp.toPx()
        drawRoundRect(
            color = ink.copy(alpha = (0.030f + 0.008f * bulge) * depth * alpha),
            topLeft = Offset(left - grow + 1.dp.toPx(), top + 3.dp.toPx() - grow * 0.4f),
            size = Size((w - 2.dp.toPx() + grow * 2f).coerceAtLeast(0f), h - 1.dp.toPx() + grow * 1.2f),
            cornerRadius = CornerRadius(r + grow, r + grow)
        )
    }

    // 2. Thin dark outer edge.
    val edge = 0.6.dp.toPx()
    drawRoundRect(
        color = Color.Black.copy(alpha = 0.14f * depth * alpha),
        topLeft = Offset(left - edge / 2f, top - edge / 2f),
        size = Size(w + edge, h + edge),
        cornerRadius = CornerRadius(r + edge / 2f, r + edge / 2f),
        style = Stroke(width = edge)
    )

    // 3. Almost-clear body, a little brighter in the upper middle (the lens).
    drawRoundRect(
        color = Color.White.copy(alpha = (0.10f + 0.05f * bulge) * alpha),
        topLeft = Offset(left, top), size = Size(w, h), cornerRadius = corner
    )
    drawRoundRect(
        brush = Brush.radialGradient(
            colors = listOf(Color.White.copy(alpha = 0.30f * alpha), Color.Transparent),
            center = Offset(left + w / 2f, top + h * 0.35f),
            radius = (w * 0.7f).coerceAtLeast(1f)
        ),
        topLeft = Offset(left, top), size = Size(w, h), cornerRadius = corner
    )

    // 4. Inner shade: darker along the bottom and sides, fading inward. Four strokes, clipped to the pill.
    val clip = Path().apply {
        addRoundRect(RoundRect(left, top, left + w, top + h, r, r))
    }
    clipPath(clip) {
        for (i in 0 until 4) {
            val sw = (4 + 2 * i).dp.toPx()
            val out = 2.dp.toPx()
            drawRoundRect(
                color = ink.copy(alpha = (0.040f + 0.005f * bulge) * alpha),
                topLeft = Offset(left - out, top - out - 1.2.dp.toPx()),
                size = Size(w + out * 2f, h + out * 2f),
                cornerRadius = CornerRadius(r + out, r + out),
                style = Stroke(width = sw)
            )
        }
    }

    // 5. Bright inner rim: strongest on top, soft in the middle, a bounce of light at the bottom.
    val rw = 1.2.dp.toPx()
    drawRoundRect(
        brush = Brush.verticalGradient(
            0f to Color.White.copy(alpha = alpha),
            0.5f to Color.White.copy(alpha = 0.35f * alpha),
            1f to Color.White.copy(alpha = 0.75f * alpha),
            startY = top, endY = top + h
        ),
        topLeft = Offset(left + rw / 2f, top + rw / 2f),
        size = Size((w - rw).coerceAtLeast(0f), (h - rw).coerceAtLeast(0f)),
        cornerRadius = CornerRadius((r - rw / 2f).coerceAtLeast(0f)),
        style = Stroke(width = rw)
    )
}

/**
 * Dark and True-black themes: "clear glass", the dark twin of [drawLightGlass]. The old look was a flat white
 * fill + top gloss + lens, which just reads as a grey tinted slab. Real glass is nearly clear in the middle and
 * bright where light bends at the edge, so this is built from depth instead of tint:
 *   a soft shadow outside the pill only (the body stays see-through), a thin dark outer edge, a barely-there
 *   body, an edge glow that fades inward (stronger on top), a faint lens, a short specular glint under the top
 *   edge, and a crisp top-lit rim. Neutral white throughout, no accent tint.
 * [strength] > 1 is a pill on a flat track (segmented control): the body gets a little more lift so it
 * does not vanish into the track. All layers are stacked translucent shapes, so no blur API is needed.
 */
private fun DrawScope.drawDarkGlass(
    left: Float, top: Float, w: Float, h: Float, r: Float,
    bulge: Float, stretch: Float, squash: Float, dir: Float, alpha: Float, strength: Float
) {
    val corner = CornerRadius(r, r)
    val flat = ((strength - 1f) * 0.7f).coerceIn(0f, 1f)
    val depth = strength.coerceAtMost(2f)
    val clip = Path().apply { addRoundRect(RoundRect(left, top, left + w, top + h, r, r)) }

    // 1. Shadow, only OUTSIDE the pill: five growing faint layers, clipped so the body stays see-through.
    clipPath(clip, ClipOp.Difference) {
        for (i in 0 until 5) {
            val grow = i * 1.3.dp.toPx()
            drawRoundRect(
                color = Color.Black.copy(alpha = (0.05f * minOf(depth, 1.6f) + 0.01f * bulge) * alpha),
                topLeft = Offset(left - grow + 1.dp.toPx(), top + 3.dp.toPx() - grow * 0.4f),
                size = Size((w - 2.dp.toPx() + grow * 2f).coerceAtLeast(0f), h - 1.dp.toPx() + grow * 1.2f),
                cornerRadius = CornerRadius(r + grow, r + grow)
            )
        }
        // 2. Thin dark outer edge, separates the pill from a lighter track or a bright blur.
        val edge = 0.6.dp.toPx()
        drawRoundRect(
            color = Color.Black.copy(alpha = 0.30f * minOf(depth, 1.5f) * alpha),
            topLeft = Offset(left - edge / 2f, top - edge / 2f),
            size = Size(w + edge, h + edge),
            cornerRadius = CornerRadius(r + edge / 2f, r + edge / 2f),
            style = Stroke(width = edge)
        )
    }

    // 3. Almost-clear body.
    drawRoundRect(
        color = Color.White.copy(alpha = (0.025f + 0.02f * bulge + 0.05f * flat) * alpha),
        topLeft = Offset(left, top), size = Size(w, h), cornerRadius = corner
    )

    clipPath(clip) {
        val out = 2.dp.toPx()
        // 4. Edge glow: nine nested strokes shifted down (glow is thicker on top), six shifted up (faint
        //    bounce at the bottom). Many thin layers keep the falloff smooth instead of banded.
        for (i in 0 until 9) {
            drawRoundRect(
                color = Color.White.copy(alpha = (0.0125f + 0.002f * bulge) * alpha),
                topLeft = Offset(left - out, top - out + 1.2.dp.toPx()),
                size = Size(w + out * 2f, h + out * 2f),
                cornerRadius = CornerRadius(r + out, r + out),
                style = Stroke(width = (1.5f + i).dp.toPx())
            )
        }
        for (i in 0 until 6) {
            drawRoundRect(
                color = Color.White.copy(alpha = 0.006f * alpha),
                topLeft = Offset(left - out, top - out - 1.dp.toPx()),
                size = Size(w + out * 2f, h + out * 2f),
                cornerRadius = CornerRadius(r + out, r + out),
                style = Stroke(width = (1.5f + i).dp.toPx())
            )
        }
        // 5. Lens: a faint brighter patch in the upper middle.
        drawRoundRect(
            brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = 0.045f * alpha), Color.Transparent),
                center = Offset(left + w / 2f, top + h * 0.30f),
                radius = (w * 0.55f).coerceAtLeast(1f)
            ),
            topLeft = Offset(left, top), size = Size(w, h), cornerRadius = corner
        )

        // 6. Specular glint just under the top edge, fading out at both ends.
        val inset = r * 0.75f
        val gx0 = left + inset
        val gx1 = left + w - inset
        if (gx1 - gx0 > 4.dp.toPx()) {
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    0f to Color.Transparent,
                    0.5f to Color.White.copy(alpha = 0.5f * alpha),
                    1f to Color.Transparent,
                    startX = gx0, endX = gx1
                ),
                topLeft = Offset(gx0, top + 1.6.dp.toPx()),
                size = Size(gx1 - gx0, 1.1.dp.toPx()),
                cornerRadius = CornerRadius(0.55.dp.toPx())
            )
        }

        // 7. Motion streak on the trailing edge.
        val motion = ((abs(stretch) + squash * 1.3f) / 0.2f).coerceIn(0f, 1f)
        if (motion > 0.02f) {
            val startX = if (dir > 0f) left else left + w
            val endX = if (dir > 0f) left + w * 0.55f else left + w * 0.45f
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color.White.copy(alpha = 0.16f * motion * alpha), Color.Transparent),
                    startX = startX, endX = endX
                ),
                topLeft = Offset(left, top), size = Size(w, h), cornerRadius = corner
            )
        }
    }

    // 8. Crisp rim: bright on top, a quiet middle, a soft return light at the bottom.
    val sw = 1.dp.toPx()
    drawRoundRect(
        brush = Brush.verticalGradient(
            0f to Color.White.copy(alpha = (0.55f + 0.15f * bulge).coerceAtMost(0.8f) * alpha),
            0.45f to Color.White.copy(alpha = 0.10f * alpha),
            1f to Color.White.copy(alpha = 0.30f * alpha),
            startY = top, endY = top + h
        ),
        topLeft = Offset(left + sw / 2f, top + sw / 2f),
        size = Size((w - sw).coerceAtLeast(0f), (h - sw).coerceAtLeast(0f)),
        cornerRadius = CornerRadius((r - sw / 2f).coerceAtLeast(0f)),
        style = Stroke(width = sw)
    )
}
