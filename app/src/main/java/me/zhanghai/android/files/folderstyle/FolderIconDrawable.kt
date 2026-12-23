/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.folderstyle

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import androidx.annotation.ColorInt
import androidx.core.graphics.ColorUtils
import me.zhanghai.android.files.R
import me.zhanghai.android.files.compat.getDrawableCompat
import kotlin.math.roundToInt

/**
 * The folder of the file lists in [color], with [icon] stamped on its front in a darker shade of
 * the same colour. Keeps the shape and size of R.drawable.file_directory_thumbnail.
 */
class FolderIconDrawable(
    context: Context,
    val icon: FolderIcon,
    @ColorInt val color: Int
) : Drawable() {
    private val folder = context.getDrawableCompat(R.drawable.file_directory_thumbnail).mutate()
        .apply { setTint(color) }
    private val glyph = context.getDrawableCompat(icon.iconRes).mutate()
        .apply { setTint(ColorUtils.blendARGB(color, Color.BLACK, GLYPH_SHADE)) }

    override fun getIntrinsicWidth(): Int = folder.intrinsicWidth

    override fun getIntrinsicHeight(): Int = folder.intrinsicHeight

    override fun draw(canvas: Canvas) {
        // Fitted to the folder's proportions in whatever bounds are given.
        val unit = minOf(bounds.width() / WIDTH, bounds.height() / HEIGHT)
        val left = bounds.exactCenterX() - unit * WIDTH / 2
        val top = bounds.exactCenterY() - unit * HEIGHT / 2
        folder.setBounds(
            left.roundToInt(), top.roundToInt(),
            (left + unit * WIDTH).roundToInt(), (top + unit * HEIGHT).roundToInt()
        )
        folder.draw(canvas)
        val half = unit * GLYPH_SIZE / 2
        val centerX = bounds.exactCenterX()
        val centerY = top + unit * GLYPH_CENTER_Y
        glyph.setBounds(
            (centerX - half).roundToInt(), (centerY - half).roundToInt(),
            (centerX + half).roundToInt(), (centerY + half).roundToInt()
        )
        glyph.draw(canvas)
    }

    override fun setAlpha(alpha: Int) {
        folder.alpha = alpha
        glyph.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        folder.colorFilter = colorFilter
        glyph.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    private companion object {
        // In the units of the folder's viewport.
        const val WIDTH = 24f
        const val HEIGHT = 20f
        const val GLYPH_SIZE = 10.5f
        const val GLYPH_CENTER_Y = 12.4f
        const val GLYPH_SHADE = 0.55f
    }
}
