/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Progressive blur over the top edge: content scrolling up fades from sharp to blurred under the
 * status bar instead of being cut off or colliding with the clock and icons.
 */
object ScrollEdgeBlur {
    private const val EXTRA_BAND_DP = 28

    // The library takes the radius in pixels (it clamps at 100), so scale with the density.
    private const val MAX_BLUR_RADIUS_DP = 14f

    /** Wraps [content], which holds [scroller], in a frame that also holds the blur band. */
    fun wrapTop(content: View, scroller: View): FrameLayout {
        val wrapper = FrameLayout(content.context)
        wrapper.addView(
            content, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        val band = attachTop(wrapper, scroller)
        @Suppress("DEPRECATION")
        wrapper.setOnApplyWindowInsetsListener { _, insets ->
            band.setStatusBarHeight(insets.systemWindowInsetTop)
            // Not consumed: the content below still applies the insets itself.
            insets
        }
        return wrapper
    }

    /**
     * Adds the blur band to the top of [parent], which must contain [scroller]. The band covers
     * the status bar plus a little more; it only blurs, it does not darken.
     */
    fun attachTop(parent: FrameLayout, scroller: View): Band {
        val context = parent.context
        val density = context.resources.displayMetrics.density
        if (DebugFlags.on("noblur")) {
            return Band(parent, View(context), 0)
        }
        // The band must not be inside what it blurs: use the child of [parent] that holds the list.
        var source: View = scroller
        while (source.parent !== parent && source.parent is View) {
            source = source.parent as View
        }
        val blur = GpuGlassView(context).apply {
            backdrop = source
            fadeTop = true
            blurPx = MAX_BLUR_RADIUS_DP * density
        }
        val band = Band(parent, blur, (EXTRA_BAND_DP * density).toInt())
        parent.addView(blur, band.params())
        return band
    }

    class Band(
        private val parent: View,
        private val blur: View,
        private val extraPx: Int
    ) {
        private var statusBarPx = 0

        fun params() = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, statusBarPx + extraPx, Gravity.TOP
        )

        fun setStatusBarHeight(px: Int) {
            if (px != statusBarPx) {
                statusBarPx = px
                blur.layoutParams = params()
            }
        }

        /** For screens that do not see the window insets themselves. */
        fun refreshFromRootInsets() {
            ViewCompat.getRootWindowInsets(parent)
                ?.getInsets(WindowInsetsCompat.Type.statusBars())
                ?.let { setStatusBarHeight(it.top) }
        }
    }
}
