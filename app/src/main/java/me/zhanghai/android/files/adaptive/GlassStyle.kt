/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.view.View
import android.view.ViewGroup
import com.example.liquidglass.LiquidGlassTabBar
import com.example.liquidglass.LiquidGlassView

/** One place for how the navigation glass looks: dark, with a deep lens and a spectral fringe. */
object GlassStyle {
    fun applyNav(view: LiquidGlassView, backdrop: View) {
        val density = view.resources.displayMetrics.density
        view.enableDynamicBackground = true
        view.backdropSource = backdrop
        view.adaptiveLensScale = false
        view.bevelWidth = 22 * density
        view.refractionHeight = 30 * density
        view.refractionFalloff = 2f
        view.dispersionStrength = 0.22f
        view.enableSensorHighlight = true
        view.glassTint = 0x73000000
        view.downsampleScale = 3
        view.collectFrameStats = false
    }

    /**
     * The tab bar draws its moving lens with a private child view. Make that lens refract harder
     * and overflow the bar a little, like a bead of glass sitting on top of it. Best effort: if
     * the library changes, the bar simply keeps its default lens.
     */
    fun tuneDroplet(bar: LiquidGlassTabBar) {
        try {
            val field = LiquidGlassTabBar::class.java.getDeclaredField("droplet")
            field.isAccessible = true
            val droplet = field.get(bar) as? LiquidGlassView ?: return
            val density = bar.resources.displayMetrics.density
            droplet.bevelWidth = 18 * density
            droplet.refractionHeight = 36 * density
            droplet.dispersionStrength = 0.25f
            droplet.glassTint = 0x1AFFFFFF
            droplet.scaleY = DROPLET_SCALE_Y
            bar.clipChildren = false
            (bar.parent as? ViewGroup)?.clipChildren = false
        } catch (ignored: Throwable) {
        }
    }

    private const val DROPLET_SCALE_Y = 1.18f
}
