/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.drawable.Drawable

/** The page being left, sliding off the page behind it. Goes over the live screen as an overlay. */
class BackSlideDrawable(
    private val front: Bitmap,
    val behind: Bitmap?,
    private val pageColor: Int,
    private val direction: Int,
    density: Float
) : Drawable() {
    private val pagePaint = Paint()
    private val dimPaint = Paint()
    private val shadowWidth = SHADOW_WIDTH_DP * density
    private val shadowPaint = Paint().apply {
        shader = LinearGradient(
            0f, 0f, -direction * shadowWidth, 0f, SHADOW_COLOR, Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
    }

    /** From 0, where the page in front covers everything, to the width, where it is gone. */
    var offset = 0f
        set(value) {
            if (field != value) {
                field = value
                invalidateSelf()
            }
        }

    override fun draw(canvas: Canvas) {
        val width = bounds.width()
        val height = bounds.height().toFloat()
        val save = canvas.save()
        canvas.clipRect(bounds)
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        if (offset > 0f) {
            if (behind != null) {
                canvas.drawBitmap(
                    behind, direction * BackSlideMath.behindOffset(offset, width), 0f, pagePaint
                )
            } else {
                val alpha = pagePaint.alpha
                pagePaint.color = pageColor
                pagePaint.alpha = alpha
                canvas.drawRect(0f, 0f, width.toFloat(), height, pagePaint)
            }
        }
        if (offset > 0f && offset < width) {
            dimPaint.color = Color.BLACK
            dimPaint.alpha = (BackSlideMath.dim(offset, width) * 255).toInt()
            canvas.drawRect(0f, 0f, width.toFloat(), height, dimPaint)
            // The edge the page behind shows at.
            canvas.translate(if (direction > 0) offset else width - offset, 0f)
            canvas.drawRect(
                minOf(0f, -direction * shadowWidth), 0f, maxOf(0f, -direction * shadowWidth),
                height, shadowPaint
            )
            canvas.translate(if (direction > 0) 0f else -width.toFloat(), 0f)
            canvas.drawBitmap(front, 0f, 0f, pagePaint)
        } else if (offset <= 0f) {
            canvas.drawBitmap(front, 0f, 0f, pagePaint)
        }
        canvas.restoreToCount(save)
    }

    override fun getAlpha(): Int = pagePaint.alpha

    override fun setAlpha(alpha: Int) {
        if (pagePaint.alpha != alpha) {
            pagePaint.alpha = alpha
            invalidateSelf()
        }
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    private companion object {
        const val SHADOW_WIDTH_DP = 14f
        const val SHADOW_COLOR = 0x29000000
    }
}
