/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.View
import androidx.annotation.RequiresApi
import kotlin.math.roundToInt

/**
 * Draws the dock as liquid while it collapses or expands, standing in for the glass views. Gone
 * at rest, so it costs nothing then. Tint and outline follow [GlassStyle] so the hand-over with
 * the real glass does not flash.
 */
@SuppressLint("ViewConstructor")
class DockMorphView(context: Context, private val backdrop: View) : View(context) {
    private val density = resources.displayMetrics.density
    private val night = GlassStyle.isNight(this)
    private val solid = GlassStyle.isSolid(context)
    private val fillColor = when {
        solid -> GlassStyle.solidColor(this)
        night -> 0xF02A2A2E.toInt()
        else -> 0xE6FFFFFF.toInt()
    }
    private val rimColor = when {
        night -> 0x66FFFFFF
        solid -> GlassStyle.SOLID_HAIRLINE
        else -> GlassStyle.GLASS_HAIRLINE
    }
    private val shadowColor = 0x2E000000
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = fillColor
    }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density
        color = rimColor
    }
    private val path = Path()
    private val piece = Path()
    private val rect = RectF()
    private val neck = FloatArray(16)
    private val mirror = Matrix()

    /** Right to left: positions count from the right edge, as the tabs do. */
    var mirrored = false

    private var blobs = emptyList<DockMorph.Blob>()
    private var icons = emptyList<Pair<Drawable, DockMorph.Icon>>()
    private var strength = 0f

    // Frosted glass under the drops (Android 12+): the content is re-referenced, not re-rendered,
    // blurred on the GPU and clipped to the liquid shape. Only runs during the transition.
    private val frost = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !solid) {
        RenderNode("dockMorph").apply {
            val radius = FROST_BLUR_DP * density
            setRenderEffect(
                RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)
            )
        }
    } else {
        null
    }
    private val frostTint = if (night) 0xB3242428.toInt() else 0xCCFFFFFF.toInt()
    private val pathBounds = RectF()

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        // Above the glass, which has elevation in light mode; no outline, so no shadow of its own.
        outlineProvider = null
        elevation = 10 * density
    }

    fun update(
        blobs: List<DockMorph.Blob>,
        icons: List<Pair<Drawable, DockMorph.Icon>>,
        strength: Float
    ) {
        this.blobs = blobs
        this.icons = icons
        this.strength = strength
        invalidate()
    }

    override fun hasOverlappingRendering(): Boolean = false

    private fun addBlob(blob: DockMorph.Blob) {
        rect.set(
            blob.cx - blob.halfWidth, blob.cy - blob.radius, blob.cx + blob.halfWidth,
            blob.cy + blob.radius
        )
        piece.reset()
        piece.addRoundRect(rect, blob.radius, blob.radius, Path.Direction.CW)
        if (!path.op(piece, Path.Op.UNION)) {
            path.addPath(piece)
        }
    }

    private fun addNeck(a: DockMorph.Blob, b: DockMorph.Blob) {
        if (!DockMorph.neck(a, b, neck)) {
            return
        }
        piece.reset()
        piece.moveTo(neck[0], neck[1])
        piece.cubicTo(neck[2], neck[3], neck[4], neck[5], neck[6], neck[7])
        piece.lineTo(neck[8], neck[9])
        piece.cubicTo(neck[10], neck[11], neck[12], neck[13], neck[14], neck[15])
        piece.close()
        if (!path.op(piece, Path.Op.UNION)) {
            path.addPath(piece)
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (blobs.isEmpty() || strength <= 0f) {
            return
        }
        path.reset()
        for (blob in blobs) {
            addBlob(blob)
        }
        for (i in 0 until blobs.size - 1) {
            addNeck(blobs[i], blobs[i + 1])
        }
        if (mirrored) {
            mirror.setScale(-1f, 1f, width / 2f, 0f)
            path.transform(mirror)
        }
        fill.alpha = (Color.alpha(fillColor) * strength).roundToInt()
        if (!night && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val shadowAlpha = (Color.alpha(shadowColor) * strength).roundToInt()
            fill.setShadowLayer(10 * density, 0f, 3 * density, shadowAlpha shl 24)
        }
        rim.alpha = (Color.alpha(rimColor) * strength).roundToInt()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && frost != null &&
            canvas.isHardwareAccelerated) {
            drawFrost(canvas)
        } else {
            canvas.drawPath(path, fill)
        }
        canvas.drawPath(path, rim)
        for ((drawable, icon) in icons) {
            val alpha = (255 * strength * icon.alpha).roundToInt()
            if (alpha <= 0) {
                continue
            }
            val half = icon.size / 2
            val x = if (mirrored) width - icon.x else icon.x
            drawable.setBounds(
                (x - half).roundToInt(), (icon.y - half).roundToInt(),
                (x + half).roundToInt(), (icon.y + half).roundToInt()
            )
            drawable.alpha = alpha
            drawable.draw(canvas)
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun drawFrost(canvas: Canvas) {
        val node = frost ?: return
        path.computeBounds(pathBounds, true)
        val pad = (FROST_BLUR_DP * density).roundToInt()
        val left = pathBounds.left.toInt() - pad
        val top = pathBounds.top.toInt() - pad
        val right = pathBounds.right.toInt() + pad
        val bottom = pathBounds.bottom.toInt() + pad
        if (right <= left || bottom <= top) {
            return
        }
        node.setPosition(left, top, right, bottom)
        val recording = node.beginRecording()
        try {
            recording.translate((backdrop.left - left).toFloat(), (backdrop.top - top).toFloat())
            backdrop.draw(recording)
        } finally {
            node.endRecording()
        }
        node.alpha = strength
        val save = canvas.save()
        canvas.clipPath(path)
        canvas.drawRenderNode(node)
        canvas.drawColor((frostTint and 0xFFFFFF) or
            ((Color.alpha(frostTint) * strength).roundToInt() shl 24))
        canvas.restoreToCount(save)
    }

    private companion object {
        const val FROST_BLUR_DP = 10
    }
}
