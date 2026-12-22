/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import androidx.annotation.ColorInt
import androidx.core.graphics.ColorUtils
import kotlin.math.min
import kotlin.math.roundToInt

/** A coloured glyph on a rounded tile that is a faint tint of the same colour. */
class IconTileDrawable(context: Context, glyph: Drawable, @ColorInt color: Int) : Drawable() {
    private val size = (SIZE_DP * context.resources.displayMetrics.density).roundToInt()
    private val glyph = glyph.mutate().apply { setTint(color) }
    private val tileAlpha: Int
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        val isNight = (context.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        tileAlpha = if (isNight) 0x33 else 0x21
        paint.color = ColorUtils.setAlphaComponent(color, tileAlpha)
    }

    override fun getIntrinsicWidth(): Int = size

    override fun getIntrinsicHeight(): Int = size

    override fun draw(canvas: Canvas) {
        val side = min(bounds.width(), bounds.height()).toFloat()
        val left = bounds.exactCenterX() - side / 2
        val top = bounds.exactCenterY() - side / 2
        val radius = side * CORNER_FRACTION
        canvas.drawRoundRect(left, top, left + side, top + side, radius, radius, paint)
        val inset = side * (1 - GLYPH_FRACTION) / 2
        glyph.setBounds(
            (left + inset).roundToInt(), (top + inset).roundToInt(),
            (left + side - inset).roundToInt(), (top + side - inset).roundToInt()
        )
        glyph.draw(canvas)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = tileAlpha * alpha / 255
        glyph.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        glyph.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    private companion object {
        const val SIZE_DP = 32
        const val CORNER_FRACTION = 0.28f
        const val GLYPH_FRACTION = 0.6f
    }
}
