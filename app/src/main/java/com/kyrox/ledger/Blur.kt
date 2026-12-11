package com.kyrox.ledger

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RecordingCanvas
import android.graphics.RectF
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

/** The view whose pixels are blurred behind nav bar and sheets (the main content layer). */
object BlurSource {
    @Volatile
    var view: View? = null
}

private const val BLUR_RADIUS = 25f

// Dialog / menu glass only (allCorners panels): the backdrop is saturated after the blur, the tint is
// a little thinner so the page shows through, and a soft top light plus a specular rim give it depth.
private const val GLASS_SATURATION = 1.6f
private const val GLASS_TINT_KEEP = 0.8f

private fun scaleAlpha(c: Int, f: Float): Int =
    ((((c ushr 24) * f).toInt().coerceIn(0, 255)) shl 24) or (c and 0x00FFFFFF)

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
        postInvalidateOnAnimation()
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
            val blur = RenderEffect.createBlurEffect(BLUR_RADIUS, BLUR_RADIUS, Shader.TileMode.CLAMP)
            n.setRenderEffect(
                if (allCorners && !pill) {
                    // Blur first, then boost the colour, like a frosted glass over a bright wallpaper.
                    val sat = ColorMatrix().apply { setSaturation(GLASS_SATURATION) }
                    RenderEffect.createChainEffect(
                        RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(sat)),
                        blur
                    )
                } else blur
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

        val glass = allCorners && !pill
        canvas.save()
        canvas.clipRect(0f, 0f, w, h)
        paint.style = Paint.Style.FILL
        // Without a blur underneath, make the tint nearly opaque so text stays readable.
        paint.color = when {
            !blurred -> (tint and 0x00FFFFFF) or (0xEB shl 24)
            glass -> scaleAlpha(tint, GLASS_TINT_KEEP)
            else -> tint
        }
        rect.set(0f, 0f, w, bottom)
        canvas.drawRoundRect(rect, r, r, paint)
        if (glass && blurred) {
            // Soft light falling from the top edge.
            paint.shader = LinearGradient(
                0f, 0f, 0f, bottom * 0.55f,
                0x26FFFFFF.toInt(), 0x00FFFFFF.toInt(), Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(rect, r, r, paint)
            paint.shader = null
        }

        paint.style = Paint.Style.STROKE
        // 0.5dp hairline (HairlineWidth in Theme.kt), inset by half its width so it stays inside the panel.
        val hair = density * 0.5f
        paint.strokeWidth = hair
        paint.color = stroke
        rect.set(hair / 2f, hair / 2f, w - hair / 2f, bottom - hair / 2f)
        canvas.drawRoundRect(rect, r, r, paint)
        if (glass && blurred && stroke != 0) {
            // Specular rim: bright at the top-left and bottom-right corners, fading along the sides.
            val rimW = density * 1.2f
            paint.strokeWidth = rimW
            paint.shader = LinearGradient(
                0f, 0f, w, bottom,
                intArrayOf(0xA6FFFFFF.toInt(), 0x1FFFFFFF, 0x00FFFFFF, 0x66FFFFFF.toInt()),
                floatArrayOf(0f, 0.3f, 0.7f, 1f),
                Shader.TileMode.CLAMP
            )
            rect.set(rimW / 2f, rimW / 2f, w - rimW / 2f, bottom - rimW / 2f)
            canvas.drawRoundRect(rect, r, r, paint)
            paint.shader = null
        }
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
    val tint = (if (tinted) p.navPanel else p.panel).toArgb()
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
