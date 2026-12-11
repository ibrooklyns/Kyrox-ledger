package com.kyrox.ledger

import android.content.Context
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RecordingCanvas
import android.graphics.RectF
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.os.Build
import android.view.View
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

// =============================================================================================
// Live backdrop blur.
//
// This is the same technique the dialer uses (BlurHelper / BlurPill / BlurSheet): every frame a
// RenderNode that carries a blur RenderEffect is filled with a re-draw of the view that sits
// *behind* the panel, shifted so it lines up, clipped to the panel's rounded outline, and then
// drawn into the panel. It needs Android 12 (API 31); older phones get a plain tinted panel.
// =============================================================================================

/**
 * Decides when the glass redraws, so it costs next to nothing while nothing moves.
 *
 *  * Active (a touch, a panel opening, the nav pill moving, a size change, within the last [ACTIVE_MS]): every
 *    glass view redraws on every frame, so the blur follows the page exactly.
 *  * Idle: the loop STOPS. Dialogs, floating cards, menus and sheets freeze on the last frame they drew: no
 *    re-recording of the page, no per-frame work, nothing updates under an open card. The nav bar keeps one
 *    slow safety refresh ([NAV_SAFETY_MS]) in case the page behind it changed without a touch (data arriving).
 *  * Paused (app in recents / background): everything stops.
 * Any [poke] after an idle spell wakes every registered view again.
 */
object BlurActivity {
    private const val ACTIVE_MS = 1600L
    const val NAV_SAFETY_MS = 2000L
    @Volatile private var last = 0L
    private val views = HashSet<View>()

    /** The app is not in the foreground (recents, another app, screen off): the glass does nothing at all. */
    @Volatile var paused = false

    fun register(v: View) { views.add(v) }
    fun unregister(v: View) { views.remove(v) }

    /** Something may have moved (touch, a panel opening, the pill springing): redraw at full rate for a while. */
    fun poke() {
        val wasIdle = !active()
        last = android.os.SystemClock.uptimeMillis()
        if (wasIdle) wake()
    }

    /** Restarts every glass view's loop (they stop themselves when idle or paused). */
    fun wake() {
        for (v in views.toList()) v.postInvalidateOnAnimation()
    }

    fun active(): Boolean = android.os.SystemClock.uptimeMillis() - last < ACTIVE_MS

    /**
     * Asks [v] for its next frame: the next vsync while active. Idle: nothing, except [idleTickMs] > 0 (the nav
     * bar) which refreshes slowly. Paused: nothing.
     */
    fun next(v: View, idleTickMs: Long = 0L) {
        when {
            paused -> Unit
            active() -> v.postInvalidateOnAnimation()
            idleTickMs > 0L -> v.postInvalidateDelayed(idleTickMs)
        }
    }
}

/** The view whose pixels are blurred behind nav bar and sheets (the main content layer). */
object BlurSource {
    @Volatile
    var view: View? = null
}

private const val BLUR_RADIUS = 25f

/** Dim for people who don't want the glass look (Power save, or Transparency at 0): the page goes clearly darker. */
const val SolidScrim = 0.60f

/**
 * The dim behind dialogs, cards and sheets: [GlassScrim] normally, [SolidScrim] in Power save or with the
 * Transparency setting at 0, where the cards are solid and the page behind should recede.
 */
@Composable
fun glassScrim(): Float {
    val solid = PowerSave.on || LocalPalette.current.transparency <= 0.02f
    return if (solid) SolidScrim else GlassScrim
}

/** How much the page behind dialogs, cards and sheets is blurred: very slight. Raise for a stronger effect. */
val PageBlur = 3.dp

/** Colour boost applied to the blurred backdrop (Apple's material saturates what it blurs, so it stays vivid). */
const val GlassSaturation = 1.7f

/**
 * ONE dim for everything that floats over the page: dialogs, floating cards and bottom sheets. Before, dialogs
 * took the system window dim (a different, darker value) and sheets a 0.30 scrim, so the same page looked
 * lighter or darker behind each kind of card.
 */
const val GlassScrim = 0.22f

/**
 * Large glass surfaces (dialogs, floating cards, popup menus, sheets) keep at least this share of their tint
 * opaque, whatever the Transparency setting says. The page behind them is live, so a see-through tint made every
 * card take the colour of whatever sat behind it (a blue Running pill = a navy card, a white avatar = a light
 * smear). The slider still works; it just moves within the upper part of the range. The nav bar is not affected.
 */
const val GlassCardBase = 0.15f

/** Raises the alpha of a glass tint to [GlassCardBase] + (1 - [GlassCardBase]) * alpha. */
fun Color.cardSolid(): Color = copy(alpha = GlassCardBase + (1f - GlassCardBase) * alpha)

class BlurPanelView(context: Context) : View(context) {

    private var pill = false
    /** true = all four corners round by [corner] (dialogs, popup menus); false = sheet (top corners only). */
    private var allCorners = false
    private var corner = 0f
    private var tint = 0
    private var stroke = 0

    private var node: RenderNode? = null
    private val loc = IntArray(2)
    private val selfLoc = IntArray(2)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    init {
        setWillNotDraw(false)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        BlurActivity.register(this)
        // A panel that just appeared (dialog, sheet, menu) animates in: draw it at full rate for a moment.
        BlurActivity.poke()
        BlurActivity.wake()
    }

    override fun onDetachedFromWindow() {
        BlurActivity.unregister(this)
        node = null
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // The card grew, shrank or moved (keyboard, content change): re-capture, then settle again.
        BlurActivity.poke()
    }

    fun configure(pill: Boolean, allCorners: Boolean, corner: Float, tint: Int, stroke: Int) {
        this.pill = pill
        this.allCorners = allCorners
        this.corner = corner
        this.tint = tint
        this.stroke = stroke
        invalidate()
    }

    override fun draw(canvas: Canvas) {
        var blurred = false
        val src = BlurSource.view
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            src != null && width > 0 && height > 0 && canvas.isHardwareAccelerated
        ) {
            blurred = try {
                blurBehind(canvas, src)
            } catch (t: Throwable) {
                false
            }
        }
        drawSkin(canvas, blurred)
        super.draw(canvas)
        // Keep redrawing so the blur follows whatever scrolls behind the panel.
        BlurActivity.next(this, if (pill) BlurActivity.NAV_SAFETY_MS else 0L)
    }

    private fun radius(): Float = if (pill) height / 2f else corner

    @RequiresApi(Build.VERSION_CODES.S)
    private fun blurBehind(canvas: Canvas, src: View): Boolean {
        val rc = canvas as? RecordingCanvas ?: return false
        val w = width
        val h = height
        val r = radius()
        var n = node
        if (n == null) {
            n = RenderNode("blurpanel")
            val sat = RenderEffect.createColorFilterEffect(
                ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(GlassSaturation) })
            )
            // Inner effect runs first: blur, then boost the saturation of the blurred result.
            n.setRenderEffect(
                RenderEffect.createChainEffect(
                    sat,
                    RenderEffect.createBlurEffect(BLUR_RADIUS, BLUR_RADIUS, Shader.TileMode.CLAMP)
                )
            )
            node = n
        }
        n.setPosition(0, 0, w, h)
        val outline = Outline()
        // For sheets only the top corners are round: push the bottom edge below the view.
        outline.setRoundRect(0, 0, w, if (pill || allCorners) h else h + r.toInt(), r)
        n.setOutline(outline)
        n.setClipToOutline(true)

        // Screen coordinates for both views, so this also lines up inside a dialog or popup window
        // (their window origin is not the main window's).
        src.getLocationOnScreen(loc)
        getLocationOnScreen(selfLoc)
        val rec = n.beginRecording(w, h)
        rec.translate((loc[0] - selfLoc[0]).toFloat(), (loc[1] - selfLoc[1]).toFloat())
        src.draw(rec)
        n.endRecording()
        rc.drawRenderNode(n)
        return true
    }

    private fun drawSkin(canvas: Canvas, blurred: Boolean) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = radius()
        val bottom = if (pill || allCorners) h else h + r
        val density = resources.displayMetrics.density

        canvas.save()
        canvas.clipRect(0f, 0f, w, h)
        paint.style = Paint.Style.FILL
        // Without a blur underneath, make the tint nearly opaque so text stays readable.
        paint.color = if (blurred) tint else (tint and 0x00FFFFFF) or (0xEB shl 24)
        rect.set(0f, 0f, w, bottom)
        canvas.drawRoundRect(rect, r, r, paint)

        paint.style = Paint.Style.STROKE
        // 0.5dp hairline (HairlineWidth in Theme.kt), inset by half its width so it stays inside the panel.
        val hair = density * 0.5f
        paint.strokeWidth = hair
        paint.color = stroke
        rect.set(hair / 2f, hair / 2f, w - hair / 2f, bottom - hair / 2f)
        canvas.drawRoundRect(rect, r, r, paint)
        canvas.restore()
    }
}

/** Frosted, live-blurred panel to place behind content (nav bar pill or sheet surface). */
@Composable
fun BlurPanel(
    modifier: Modifier = Modifier,
    pill: Boolean = false,
    topCorner: Dp = 0.dp,
    /** false = no outline/rim is drawn around the panel (used by the bottom nav bar). */
    rim: Boolean = true,
    /** true = use the accent-tinted panel colour (nav bar, dialogs, popup menus). */
    tinted: Boolean = false,
    /** true = [topCorner] rounds all four corners (dialogs and popup menus) instead of just the top two. */
    allCorners: Boolean = false
) {
    val p = LocalPalette.current
    val density = LocalDensity.current
    val cornerPx = with(density) { topCorner.toPx() }
    val base = if (tinted) p.navPanel else p.panel
    // The nav bar and the small pills keep the see-through tint; every large surface uses the steadier one.
    val tint = (if (pill) base else base.cardSolid()).toArgb()
    val stroke = if (rim) p.hairline.toArgb() else 0
    if (PowerSave.on) {
        // Power save: no live blur and no per-frame redraw. A plain, nearly opaque panel in the same tint,
        // so text stays readable and the shape (pill / sheet top) is unchanged.
        val shape = when {
            pill -> RoundedCornerShape(50)
            allCorners -> RoundedCornerShape(topCorner)
            else -> RoundedCornerShape(topStart = topCorner, topEnd = topCorner)
        }
        Box(
            modifier
                .clip(shape)
                .background(Color((tint and 0x00FFFFFF) or (0xEB shl 24)))
                .then(if (rim) Modifier.hairlineBorder(shape, Color(stroke)) else Modifier)
        )
        return
    }
    // No per-frame state here: BlurPanelView.draw() already re-arms itself with
    // postInvalidateOnAnimation(), so the blur follows whatever scrolls behind the panel on its own.
    // A second loop that wrote a state every frame only recomposed this function 60-120x a second.
    AndroidView(
        factory = { ctx -> BlurPanelView(ctx) },
        modifier = modifier,
        update = { v -> v.configure(pill, allCorners, cornerPx, tint, stroke) }
    )
}

// =============================================================================================
// Account / group card surface
// =============================================================================================

/**
 * Surface of the account and group cards (the moving / draggable ones): the same tier-1 section surface,
 * hairline and Light shadow as [cardSurface], so every card on every screen sits at one elevation.
 * (Light: [Palette.sectionSurface] equals the old card colour, so only the soft shadow is new.)
 */
@Composable
fun Modifier.frostedCard(radius: Dp): Modifier {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(radius)
    return this.surfaceShadow(shape).clip(shape).background(p.sectionSurface).hairlineBorder(shape)
}
