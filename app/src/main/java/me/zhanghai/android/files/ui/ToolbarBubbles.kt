/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.view.View
import android.widget.ImageButton
import androidx.appcompat.widget.ActionMenuView
import androidx.appcompat.widget.Toolbar
import androidx.core.graphics.ColorUtils
import androidx.core.view.children
import com.google.android.material.color.MaterialColors

/**
 * Restyles a [Toolbar]'s navigation button and action buttons as floating bubbles: a round one for
 * the navigation button and one capsule that holds all actions, instead of bare icons on a bar.
 * The fill is an opaque-ish raised surface for now; glass replaces it in a later phase.
 */
object ToolbarBubbles {
    private const val BUBBLE_HEIGHT_DP = 44
    private const val BUBBLE_ALPHA = 0xF0

    fun apply(toolbar: Toolbar) {
        val density = toolbar.resources.displayMetrics.density
        val bubbleHeight = (BUBBLE_HEIGHT_DP * density).toInt()
        val verticalInset = ((toolbar.layoutParams?.height?.takeIf { it > 0 }
            ?: (56 * density).toInt()) - bubbleHeight).coerceAtLeast(0) / 2
        val fill = bubbleFill(toolbar)
        for (child in toolbar.children) {
            when {
                child is ActionMenuView -> {
                    child.background = capsule(fill, verticalInset, GradientDrawable.RECTANGLE)
                    val side = (4 * density).toInt()
                    child.setPaddingRelative(side, 0, side, 0)
                }
                child is ImageButton && child.contentDescription != null &&
                    child.contentDescription == toolbar.navigationContentDescription -> {
                    child.background = capsule(fill, verticalInset, GradientDrawable.OVAL)
                }
            }
        }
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

    private fun capsule(fill: Int, verticalInset: Int, shape: Int): InsetDrawable {
        val drawable = GradientDrawable().apply {
            this.shape = shape
            setColor(fill)
            if (shape == GradientDrawable.RECTANGLE) {
                cornerRadius = 1000f
            }
        }
        return InsetDrawable(drawable, 0, verticalInset, 0, verticalInset)
    }
}
