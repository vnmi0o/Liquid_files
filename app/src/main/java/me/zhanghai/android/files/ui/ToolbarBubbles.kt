/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.View
import android.widget.ImageButton
import androidx.appcompat.content.res.AppCompatResources
import androidx.appcompat.widget.ActionMenuView
import androidx.appcompat.widget.Toolbar
import androidx.core.graphics.ColorUtils
import androidx.core.view.children
import com.google.android.material.color.MaterialColors
import me.zhanghai.android.files.R

/**
 * Restyles a [Toolbar]'s navigation button and action buttons as floating bubbles: a true circle
 * for the navigation button and one capsule that holds all actions, instead of bare icons on a bar.
 * The fill is an opaque-ish raised surface for now; glass replaces it in a later phase.
 */
object ToolbarBubbles {
    private const val BUBBLE_SIZE_DP = 44
    private const val BUBBLE_ALPHA = 0xF0

    fun apply(toolbar: Toolbar, glass: Boolean = false) {
        val density = toolbar.resources.displayMetrics.density
        val size = BUBBLE_SIZE_DP * density
        val fill = if (glass) android.graphics.Color.TRANSPARENT else bubbleFill(toolbar)
        toolbar.overflowIcon = AppCompatResources.getDrawable(
            toolbar.context, R.drawable.more_horizontal_icon_control_normal_24dp
        )
        // Line the bubbles' outer edges up with the page's edge margin (the large title's start).
        val edge = toolbar.resources.getDimension(R.dimen.screen_edge_margin)
        for (child in toolbar.children) {
            when {
                child.id == R.id.lfHistoryButtons ->
                    child.background = BubbleDrawable(fill, size, circle = false)
                child is ActionMenuView -> {
                    child.background = BubbleDrawable(fill, size, circle = false)
                    val side = (4 * density).toInt()
                    child.setPaddingRelative(side, 0, side, 0)
                }
                child is ImageButton && child.contentDescription != null &&
                    child.contentDescription == toolbar.navigationContentDescription -> {
                    child.background = BubbleDrawable(fill, size, circle = true)
                    // The nav button is wider than the circle drawn in it; centre that circle.
                    val slack = ((child.minimumWidth.coerceAtLeast(child.width) - size) / 2f)
                        .coerceAtLeast(0f)
                    toolbar.setPaddingRelative(
                        (edge - slack).toInt().coerceAtLeast(0), toolbar.paddingTop,
                        toolbar.paddingEnd, toolbar.paddingBottom
                    )
                }
            }
        }
        toolbar.setPaddingRelative(
            toolbar.paddingStart, toolbar.paddingTop, edge.toInt(), toolbar.paddingBottom
        )
    }

    private fun bubbleFill(view: View): Int {
        val surface = MaterialColors.getColor(
            view, com.google.android.material.R.attr.colorSurface
        )
        val onSurface = MaterialColors.getColor(
            view, com.google.android.material.R.attr.colorOnSurface
        )
        // Raise the surface towards the text colour so the bubble reads against the page.
        val raised = ColorUtils.compositeColors(ColorUtils.setAlphaComponent(onSurface, 0x24), surface)
        return ColorUtils.setAlphaComponent(raised, BUBBLE_ALPHA)
    }

    /**
     * Draws a [size]-tall bubble centred in whatever bounds it is given: a circle of diameter
     * [size] when [circle], otherwise a capsule as wide as the bounds.
     */
    private class BubbleDrawable(
        fill: Int,
        private val size: Float,
        private val circle: Boolean
    ) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fill }
        private val rect = RectF()

        override fun draw(canvas: Canvas) {
            val b = bounds
            val cy = b.exactCenterY()
            if (circle) {
                val cx = b.exactCenterX()
                canvas.drawCircle(cx, cy, size / 2f, paint)
            } else {
                rect.set(b.left.toFloat(), cy - size / 2f, b.right.toFloat(), cy + size / 2f)
                canvas.drawRoundRect(rect, size / 2f, size / 2f, paint)
            }
        }

        override fun setAlpha(alpha: Int) {
            paint.alpha = alpha
            invalidateSelf()
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            paint.colorFilter = colorFilter
            invalidateSelf()
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
}
