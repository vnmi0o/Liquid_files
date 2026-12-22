/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.liquidglass.ScrollEdgeBlurView
import com.google.android.material.color.MaterialColors

/**
 * Progressive blur over the top edge: content scrolling up fades from sharp to blurred under the
 * status bar instead of being cut off or colliding with the clock and icons.
 */
object ScrollEdgeBlur {
    private const val EXTRA_BAND_DP = 28

    // The library takes the radius in pixels (it clamps at 100), so scale with the density.
    private const val MAX_BLUR_RADIUS_DP = 14f

    /** How far down the band reaches from the top of the list it covers. */
    fun bandHeight(view: View): Int {
        val statusBar = ViewCompat.getRootWindowInsets(view)
            ?.getInsets(WindowInsetsCompat.Type.statusBars())?.top ?: 0
        return statusBar + (EXTRA_BAND_DP * view.resources.displayMetrics.density).toInt()
    }

    /** Wraps [content], which holds [scroller], in a frame that also holds the blur band. */
    fun wrapTop(content: View, scroller: View): FrameLayout {
        val pageColor = (content.background as? ColorDrawable)?.color
            ?: MaterialColors.getColor(content, com.google.android.material.R.attr.colorSurface)
        val wrapper = SpillFrameLayout(content.context, pageColor)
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
        if (!GlassStyle.isEnabled) {
            val fade = EdgeFadeView(context, scroller)
            val band = Band(parent, fade, (EXTRA_BAND_DP * density).toInt())
            parent.addView(fade, band.params())
            return band
        }
        val blur = ScrollEdgeBlurView(context).apply {
            edge = ScrollEdgeBlurView.Edge.TOP
            maxBlurRadius = MAX_BLUR_RADIUS_DP * density
        }
        val band = Band(parent, blur, (EXTRA_BAND_DP * density).toInt())
        parent.addView(blur, band.params())
        blur.bindScrollView(scroller)
        return band
    }

    /**
     * The blur also samples a strip above its parent. With nothing drawn there the blurred layer
     * turns translucent at the top edge and the sharp rows show through, so the page colour spills
     * over, as in CoordinatorScrollingFrameLayout.
     */
    private class SpillFrameLayout(context: Context, pageColor: Int) : FrameLayout(context) {
        private val spillPaint = Paint().apply { color = pageColor }

        override fun draw(canvas: Canvas) {
            canvas.drawRect(
                -width.toFloat(), -height.toFloat(), 2f * width, 2f * height, spillPaint
            )
            super.draw(canvas)
        }
    }

    /** Without glass: the page's own colour fades over the rows once they have scrolled. */
    private class EdgeFadeView(context: Context, private val scroller: View) : View(context) {
        private val fade = GradientDrawable()
        private var isScrolled = false
        private val onScroll = ViewTreeObserver.OnScrollChangedListener { update() }

        init {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            val color = pageColor()
            fade.orientation = GradientDrawable.Orientation.TOP_BOTTOM
            fade.colors = intArrayOf(
                color, ColorUtils.setAlphaComponent(color, 0xCC),
                ColorUtils.setAlphaComponent(color, 0)
            )
            viewTreeObserver.addOnScrollChangedListener(onScroll)
            update()
        }

        override fun onDetachedFromWindow() {
            viewTreeObserver.removeOnScrollChangedListener(onScroll)
            super.onDetachedFromWindow()
        }

        private fun update() {
            val scrolled = scroller.canScrollVertically(-1)
            if (scrolled != isScrolled) {
                isScrolled = scrolled
                invalidate()
            }
        }

        override fun onDraw(canvas: Canvas) {
            if (isScrolled) {
                fade.setBounds(0, 0, width, height)
                fade.draw(canvas)
            }
        }

        private fun pageColor(): Int {
            var view: View? = scroller
            while (view != null) {
                val color = (view.background as? ColorDrawable)?.color
                if (color != null && Color.alpha(color) == 0xFF) {
                    return color
                }
                view = view.parent as? View
            }
            return MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurface)
        }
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
