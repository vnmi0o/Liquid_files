/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.util.AttributeSet
import android.view.View
import android.view.ViewTreeObserver
import androidx.core.graphics.alpha
import androidx.core.graphics.blue
import androidx.core.graphics.green
import androidx.core.graphics.red

/**
 * Glass drawn entirely on the GPU: the backdrop view is recorded into a RenderNode (children
 * replay their cached display lists, nothing is read back to the CPU), and a blur plus, from
 * Android 13, an AGSL lens (refraction at the rim, optional colour fringe) is applied to that node
 * as a RenderEffect. Older versions get blur only, or a plain tint below Android 12.
 */
class GpuGlassView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {
    private val density = resources.displayMetrics.density

    var backdrop: View? = null
        set(value) {
            field = value
            invalidate()
        }

    var cornerRadiusPx = 0f
        set(value) {
            field = value
            effectDirty = true
            invalidate()
        }

    /** Tint laid over the glass, as ARGB. */
    var tintColor = 0x73000000
        set(value) {
            field = value
            effectDirty = true
            invalidate()
        }

    var blurPx = 6 * density
        set(value) {
            field = value
            effectDirty = true
            invalidate()
        }

    var bevelPx = 14 * density
        set(value) {
            field = value
            effectDirty = true
            invalidate()
        }

    var refractionPx = 18 * density
        set(value) {
            field = value
            effectDirty = true
            invalidate()
        }

    /** 0 for none; around 1 is a clearly visible colour fringe at the rim. */
    var dispersion = 0f
        set(value) {
            field = value
            effectDirty = true
            invalidate()
        }

    /** Top-edge progressive blur instead of a glass capsule: blurred backdrop fading out downwards. */
    var fadeTop = false
        set(value) {
            field = value
            effectDirty = true
            invalidate()
        }

    /** When true no backdrop is captured: just a translucent fill with a light edge. */
    var flat = false
        set(value) {
            field = value
            invalidate()
        }

    private val node = RenderNode("gpuGlass")
    private val clip = Path()
    private val rect = RectF()
    private val fallbackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density
    }
    private val locationA = IntArray(2)
    private val locationB = IntArray(2)
    private var capturing = false
    private var effectDirty = true
    private var effectWidth = 0
    private var effectHeight = 0
    private var shader: RuntimeShader? = null

    private val scrollListener = ViewTreeObserver.OnScrollChangedListener { redrawIfGlass() }
    private val layoutListener = ViewTreeObserver.OnGlobalLayoutListener { redrawIfGlass() }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnScrollChangedListener(scrollListener)
        viewTreeObserver.addOnGlobalLayoutListener(layoutListener)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnScrollChangedListener(scrollListener)
        viewTreeObserver.removeOnGlobalLayoutListener(layoutListener)
        super.onDetachedFromWindow()
    }

    private fun redrawIfGlass() {
        if (isShown && !flat && backdrop != null) {
            invalidate()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        effectDirty = true
    }

    override fun onDraw(canvas: Canvas) {
        // Glass is never captured into other glass: while one view records its backdrop, any
        // other glass drawn inside that backdrop is skipped.
        if (capturing || activeCapture != null || width == 0 || height == 0) {
            return
        }
        rect.set(0f, 0f, width.toFloat(), height.toFloat())
        val radius = cornerRadiusPx.coerceAtMost(minOf(width, height) / 2f)
        val source = backdrop
        if (flat || source == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            !canvas.isHardwareAccelerated) {
            if (!fadeTop) {
                drawFallback(canvas, radius)
            }
            return
        }
        if (effectDirty || effectWidth != width || effectHeight != height) {
            applyEffect(radius)
        }
        source.getLocationInWindow(locationA)
        getLocationInWindow(locationB)
        node.setPosition(0, 0, width, height)
        val recording = node.beginRecording(width, height)
        recording.translate(
            (locationA[0] - locationB[0]).toFloat(), (locationA[1] - locationB[1]).toFloat()
        )
        capturing = true
        activeCapture = this
        try {
            source.draw(recording)
        } finally {
            capturing = false
            activeCapture = null
            node.endRecording()
        }
        clip.rewind()
        clip.addRoundRect(rect, radius, radius, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clip)
        canvas.drawRenderNode(node)
        canvas.restore()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && !fadeTop) {
            drawEdge(canvas, radius)
            drawTint(canvas, radius)
        }
    }

    private fun applyEffect(radius: Float) {
        effectDirty = false
        effectWidth = width
        effectHeight = height
        val blur = if (blurPx >= 0.5f) {
            RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
        } else {
            null
        }
        if (fadeTop && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val fade = RuntimeShader(FADE_SHADER)
            fade.setFloatUniform("height", height.toFloat())
            val mask = RenderEffect.createRuntimeShaderEffect(fade, "content")
            node.setRenderEffect(
                if (blur != null) RenderEffect.createChainEffect(mask, blur) else mask
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val runtime = shader ?: RuntimeShader(LENS_SHADER).also { shader = it }
            runtime.setFloatUniform("size", width.toFloat(), height.toFloat())
            runtime.setFloatUniform("radius", radius)
            runtime.setFloatUniform("bevel", bevelPx)
            runtime.setFloatUniform("refraction", refractionPx)
            runtime.setFloatUniform("dispersion", dispersion)
            runtime.setFloatUniform("edge", density * 1.2f)
            runtime.setFloatUniform(
                "tint", tintColor.red / 255f, tintColor.green / 255f, tintColor.blue / 255f,
                tintColor.alpha / 255f
            )
            val lens = RenderEffect.createRuntimeShaderEffect(runtime, "content")
            node.setRenderEffect(
                if (blur != null) RenderEffect.createChainEffect(lens, blur) else lens
            )
        } else {
            node.setRenderEffect(blur)
        }
    }

    private fun drawFallback(canvas: Canvas, radius: Float) {
        fallbackPaint.color = if (flat) tintColor else (tintColor and 0x00FFFFFF) or 0xE6000000.toInt()
        canvas.drawRoundRect(rect, radius, radius, fallbackPaint)
        drawEdge(canvas, radius)
    }

    private fun drawTint(canvas: Canvas, radius: Float) {
        fallbackPaint.color = tintColor
        canvas.drawRoundRect(rect, radius, radius, fallbackPaint)
    }

    private fun drawEdge(canvas: Canvas, radius: Float) {
        edgePaint.color = 0x33FFFFFF
        rect.inset(density / 2, density / 2)
        canvas.drawRoundRect(rect, radius, radius, edgePaint)
        rect.inset(-density / 2, -density / 2)
    }

    private companion object {
        var activeCapture: GpuGlassView? = null

        const val FADE_SHADER = """
            uniform shader content;
            uniform float height;

            half4 main(float2 p) {
                float a = 1.0 - smoothstep(0.0, height, p.y);
                half4 c = content.eval(p);
                return c * half(a);
            }
        """

        const val LENS_SHADER = """
            uniform shader content;
            uniform float2 size;
            uniform float radius;
            uniform float bevel;
            uniform float refraction;
            uniform float dispersion;
            uniform float edge;
            uniform float4 tint;

            half4 main(float2 p) {
                float2 c = size * 0.5;
                float2 rel = p - c;
                float2 q = abs(rel) - (c - float2(radius));
                float d = length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - radius;
                float cover = clamp(0.5 - d, 0.0, 1.0);
                float t = clamp(-d / bevel, 0.0, 1.0);
                float2 n;
                if (q.x > 0.0 && q.y > 0.0) {
                    n = normalize(q) * sign(rel);
                } else if (q.x > q.y) {
                    n = float2(sign(rel.x), 0.0);
                } else {
                    n = float2(0.0, sign(rel.y));
                }
                float k = refraction * (1.0 - t) * (1.0 - t);
                float2 base = p - n * k;
                float fringe = dispersion * k * 0.2;
                half3 col;
                col.r = content.eval(base - n * fringe).r;
                col.g = content.eval(base).g;
                col.b = content.eval(base + n * fringe).b;
                col = col * (1.0 - tint.a) + half3(tint.rgb) * tint.a;
                float rim = 1.0 - smoothstep(0.0, edge, abs(d + edge * 0.5));
                float lit = rim * (0.18 + 0.30 * clamp(-n.y, 0.0, 1.0));
                col = col + half3(lit);
                return half4(col * cover, cover);
            }
        """
    }
}
