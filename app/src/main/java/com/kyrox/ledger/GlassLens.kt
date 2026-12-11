package com.kyrox.ledger

import android.content.Context
import android.graphics.Canvas
import android.graphics.RecordingCanvas
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.view.View
import androidx.annotation.RequiresApi

// =============================================================================================
// Refraction lens for the nav bar's glass pill (dark and True-black themes, Android 13+).
//
// Same trick as BlurPanelView: every frame a RenderNode is filled with a re-draw of the view behind
// the bar (BlurSource), aligned to this view. The node carries a RenderEffect chain: a light blur,
// then an AGSL shader that only paints inside the pill's rounded rectangle and, there, samples the
// backdrop through a lens:
//   * a slight magnification toward the middle,
//   * a strong bend at the rim (content from just OUTSIDE the pill is pulled in, the "liquid glass" edge),
//   * a tiny red/blue split at the rim (chromatic aberration),
//   * the bar's own tint on top, a bit lighter than the bar, so labels stay readable.
// Pill geometry is read from [geom] in every draw, so the lens follows the springs with no recomposition.
// Older phones, power save and the light theme simply do not add this view; the pill is then drawn
// exactly as before (clear glass over the blurred bar).
// =============================================================================================

/**
 * Pill geometry for one frame: index 0..4 = left, top, width, height, radius (px, in this view's space),
 * 5 = alpha 0..1, 6 = bulge 0..1. Null = draw nothing.
 */
typealias LensGeometry = () -> FloatArray?

private const val LENS_BLUR = 9f

private const val LENS_AGSL = """
uniform shader content;
uniform float2 size;
uniform float4 pill;
uniform float radius;
uniform float bulge;
uniform float alpha;
uniform float density;
uniform float4 tint;

half4 main(float2 p) {
    float2 c = (pill.xy + pill.zw) * 0.5;
    float2 hb = (pill.zw - pill.xy) * 0.5;
    float2 q = p - c;
    float2 d = abs(q) - (hb - float2(radius));
    float sd = length(max(d, float2(0.0))) + min(max(d.x, d.y), 0.0) - radius;
    float cover = clamp(0.5 - sd, 0.0, 1.0);
    if (cover <= 0.0) {
        return half4(0.0);
    }

    // Outward normal of the rounded rectangle.
    float2 n;
    if (d.x > 0.0 || d.y > 0.0) {
        n = normalize(max(d, float2(0.0))) * sign(q);
    } else if (d.x > d.y) {
        n = float2(sign(q.x), 0.0);
    } else {
        n = float2(0.0, sign(q.y));
    }

    // 0 deep inside .. 1 right at the rim.
    float edgeW = max(min(hb.y, 16.0 * density), 1.0);
    float t = clamp(-sd / edgeW, 0.0, 1.0);
    float rim = pow(1.0 - t, 3.0);

    float mag = 0.05 + 0.08 * bulge;
    float2 sp = c + q * (1.0 - mag) + n * rim * (9.0 + 7.0 * bulge) * density;
    float2 ca = n * rim * 1.6 * density;
    float2 lo = float2(0.5);
    float2 hi = size - float2(0.5);

    half4 cr = content.eval(clamp(sp + ca, lo, hi));
    half4 cg = content.eval(clamp(sp, lo, hi));
    half4 cb = content.eval(clamp(sp - ca, lo, hi));

    float3 col = float3(cr.r, cg.g, cb.b);
    // Same colour boost as the blurred panel (GlassSaturation in Blur.kt).
    float lum = dot(col, float3(0.2126, 0.7152, 0.0722));
    col = clamp(mix(float3(lum), col, 1.7), 0.0, 1.0);
    col = mix(col, tint.rgb, tint.a);
    col += rim * 0.05;

    float a = cover * alpha;
    return half4(half3(col * a), half(a));
}
"""

class GlassLensView(context: Context) : View(context) {

    /** Where the pill is, per frame. */
    var geom: LensGeometry? = null

    /** Straight (non-premultiplied) ARGB tint laid over the refracted backdrop. */
    var tint: Int = 0

    private var lastGeom = FloatArray(0)
    private var node: RenderNode? = null
    private var shader: RuntimeShader? = null
    private val loc = IntArray(2)
    private val selfLoc = IntArray(2)

    init {
        setWillNotDraw(false)
    }

    /** > 0 for the nav bar's lens: one slow refresh while idle. Dialog lenses leave it 0 and freeze when idle. */
    var idleTickMs: Long = 0L

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        BlurActivity.register(this)
        BlurActivity.poke()
        BlurActivity.wake()
    }

    override fun onDetachedFromWindow() {
        BlurActivity.unregister(this)
        node = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        // Keep following whatever scrolls behind the bar and whatever the pill springs do.
        BlurActivity.next(this, idleTickMs)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val src = BlurSource.view ?: return
        val g = geom?.invoke() ?: return
        // The pill moved, stretched or faded (tab change, back press): full rate until it settles.
        var moved = g.size != lastGeom.size
        if (!moved) for (i in g.indices) if (g[i] != lastGeom[i]) { moved = true; break }
        if (moved) {
            lastGeom = g.copyOf()
            BlurActivity.poke()
        }
        if (width <= 0 || height <= 0 || g.size < 7 || g[5] <= 0.01f) return
        val rc = canvas as? RecordingCanvas ?: return
        if (!canvas.isHardwareAccelerated) return
        try {
            lens(rc, src, g)
        } catch (_: Throwable) {
            // No lens this frame; the pill still shows its own glass on the blurred bar.
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun lens(rc: RecordingCanvas, src: View, g: FloatArray) {
        val w = width
        val h = height
        val density = resources.displayMetrics.density

        var s = shader
        if (s == null) {
            s = RuntimeShader(LENS_AGSL)
            shader = s
        }
        var n = node
        if (n == null) {
            n = RenderNode("glasslens")
            node = n
        }

        s.setFloatUniform("size", w.toFloat(), h.toFloat())
        s.setFloatUniform("pill", g[0], g[1], g[0] + g[2], g[1] + g[3])
        s.setFloatUniform("radius", g[4])
        s.setFloatUniform("bulge", g[6])
        s.setFloatUniform("alpha", g[5])
        s.setFloatUniform("density", density)
        val a = ((tint ushr 24) and 0xFF) / 255f
        s.setFloatUniform(
            "tint",
            ((tint ushr 16) and 0xFF) / 255f,
            ((tint ushr 8) and 0xFF) / 255f,
            (tint and 0xFF) / 255f,
            a
        )

        // A RenderEffect copies the shader's uniforms when it is made, so it is rebuilt every frame.
        n.setRenderEffect(
            RenderEffect.createChainEffect(
                RenderEffect.createRuntimeShaderEffect(s, "content"),
                RenderEffect.createBlurEffect(LENS_BLUR, LENS_BLUR, Shader.TileMode.CLAMP)
            )
        )
        n.setPosition(0, 0, w, h)

        src.getLocationOnScreen(loc)
        getLocationOnScreen(selfLoc)
        val rec = n.beginRecording(w, h)
        rec.translate((loc[0] - selfLoc[0]).toFloat(), (loc[1] - selfLoc[1]).toFloat())
        src.draw(rec)
        n.endRecording()
        rc.drawRenderNode(n)
    }
}
