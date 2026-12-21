/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.animation.ValueAnimator
import android.view.View
import android.view.ViewGroup
import com.example.liquidglass.LiquidGlassTabBar
import com.example.liquidglass.LiquidGlassView

/** One place for how the navigation glass looks: dark, with a deep lens and a spectral fringe. */
object GlassStyle {
    fun applyNav(view: LiquidGlassView, backdrop: View) {
        val density = view.resources.displayMetrics.density
        view.enableDynamicBackground = !DebugFlags.on("staticglass")
        view.backdropSource = backdrop
        view.adaptiveLensScale = false
        view.bevelWidth = 22 * density
        view.refractionHeight = 30 * density
        view.refractionFalloff = 2f
        view.dispersionStrength = 0f
        view.enableSensorHighlight = true
        view.glassTint = 0x73000000
        view.downsampleScale = 6
        view.enableOptimizedCapture = true
        view.collectFrameStats = false
    }

    fun applyGpu(view: GpuGlassView) {
        val density = view.resources.displayMetrics.density
        view.tintColor = 0x73000000
        view.blurPx = 6 * density
        view.bevelPx = 14 * density
        view.refractionPx = 16 * density
        view.dispersion = 0f
    }

    /**
     * The tab bar draws its moving lens with a private child view. Make that lens refract harder
     * and overflow the bar a little, like a bead of glass sitting on top of it. Best effort: if
     * the library changes, the bar simply keeps its default lens and this returns null.
     */
    fun tuneDroplet(bar: LiquidGlassTabBar): Lens? {
        try {
            val field = LiquidGlassTabBar::class.java.getDeclaredField("droplet")
            field.isAccessible = true
            val droplet = field.get(bar) as? LiquidGlassView ?: return null
            val density = bar.resources.displayMetrics.density
            droplet.bevelWidth = 18 * density
            droplet.refractionHeight = 36 * density
            droplet.dispersionStrength = 0f
            droplet.glassTint = 0x1AFFFFFF
            droplet.scaleY = DROPLET_SCALE_Y
            bar.clipChildren = false
            (bar.parent as? ViewGroup)?.clipChildren = false
            if (DebugFlags.on("nodroplet")) {
                droplet.visibility = android.view.View.INVISIBLE
            }
            return Lens(droplet)
        } catch (ignored: Throwable) {
            return null
        }
    }

    /** The lens only shows its rainbow fringe while a finger is on the bar. */
    class Lens(private val droplet: LiquidGlassView) {
        private var animator: ValueAnimator? = null

        /** Hidden while the pill is still opening, so the lens never shows mid-slide. */
        fun setHidden(hidden: Boolean) {
            droplet.animate().cancel()
            if (hidden) {
                droplet.alpha = 0f
            } else {
                droplet.animate().alpha(1f).setDuration(140).start()
            }
        }

        fun setActive(active: Boolean) {
            animator?.cancel()
            animator = ValueAnimator.ofFloat(
                droplet.dispersionStrength, if (active) ACTIVE_DISPERSION else 0f
            ).apply {
                duration = if (active) 120 else 260
                startDelay = if (active) 0 else 150
                addUpdateListener { droplet.dispersionStrength = it.animatedValue as Float }
                start()
            }
        }
    }

    private const val DROPLET_SCALE_Y = 1.18f
    private const val ACTIVE_DISPERSION = 0.25f
}
