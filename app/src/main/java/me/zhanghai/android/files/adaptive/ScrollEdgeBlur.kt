/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import com.example.liquidglass.ScrollEdgeBlurView

/**
 * Progressive blur over the top edge: content scrolling up fades from sharp to blurred under the
 * status bar instead of being cut off or colliding with the clock and icons.
 */
object ScrollEdgeBlur {
    private const val EXTRA_BAND_DP = 44
    // The library takes the radius in pixels, so scale it with the screen density.
    private const val MAX_BLUR_RADIUS_DP = 14f

    /**
     * Wraps [content], which holds [scroller], in a frame that also holds the blur band. The band
     * reaches from the top of the window to a little below the status bar.
     */
    fun wrapTop(content: View, scroller: View): FrameLayout {
        val context = content.context
        val density = context.resources.displayMetrics.density
        val wrapper = FrameLayout(context)
        wrapper.addView(
            content, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        val blur = ScrollEdgeBlurView(context).apply {
            edge = ScrollEdgeBlurView.Edge.TOP
            maxBlurRadius = MAX_BLUR_RADIUS_DP * density
        }
        val band = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, (EXTRA_BAND_DP * density).toInt(), Gravity.TOP
        )
        wrapper.addView(blur, band)
        blur.bindScrollView(scroller)
        @Suppress("DEPRECATION")
        wrapper.setOnApplyWindowInsetsListener { _, insets ->
            val height = insets.systemWindowInsetTop + (EXTRA_BAND_DP * density).toInt()
            if (band.height != height) {
                band.height = height
                blur.layoutParams = band
            }
            // Not consumed: the content below still applies the insets itself.
            insets
        }
        return wrapper
    }
}
