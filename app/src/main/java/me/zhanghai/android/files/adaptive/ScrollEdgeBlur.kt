/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.liquidglass.ScrollEdgeBlurView

/**
 * Progressive blur over the top edge: content scrolling up fades from sharp to blurred under the
 * status bar instead of being cut off or colliding with the clock and icons.
 */
object ScrollEdgeBlur {
    private const val EXTRA_BAND_DP = 72

    // The library takes the radius in pixels (it clamps at 100), so scale with the density.
    private const val MAX_BLUR_RADIUS_DP = 26f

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
     * Adds the blur band and a dark veil (which makes the fade read clearly) to the top of
     * [parent], which must contain [scroller]. The band covers the status bar plus a little more.
     */
    fun attachTop(parent: FrameLayout, scroller: View): Band {
        val context = parent.context
        val density = context.resources.displayMetrics.density
        val blur = ScrollEdgeBlurView(context).apply {
            edge = ScrollEdgeBlurView.Edge.TOP
            maxBlurRadius = MAX_BLUR_RADIUS_DP * density
        }
        val veil = View(context).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xCC000000.toInt(), 0x66000000, 0x00000000)
            )
            isClickable = false
        }
        val band = Band(parent, blur, veil, (EXTRA_BAND_DP * density).toInt())
        parent.addView(blur, band.params())
        parent.addView(veil, band.params())
        blur.bindScrollView(scroller)
        return band
    }

    class Band(
        private val parent: View,
        private val blur: View,
        private val veil: View,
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
                veil.layoutParams = params()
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
