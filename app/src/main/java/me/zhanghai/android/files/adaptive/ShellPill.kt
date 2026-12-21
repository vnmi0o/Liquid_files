/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.view.View
import androidx.appcompat.content.res.AppCompatResources
import com.example.liquidglass.LiquidGlassTabBar

/** The bottom pill of the compact shell: either the glass tab bar or the opaque fallback. */
interface ShellPill {
    val view: View

    var selectedTabId: Int

    /** Return true to make the clicked tab the selected one. */
    var onTabClickListener: ((PillTabBar.Tab) -> Boolean)?

    fun setTabs(tabs: List<PillTabBar.Tab>)

    companion object {
        fun from(view: View?, backdrop: View): ShellPill? =
            when (view) {
                is PillTabBar -> view
                is LiquidGlassTabBar -> GlassPill(view, backdrop)
                else -> null
            }
    }
}

/** The glass tab bar; the library draws the droplet that follows the finger. */
class GlassPill(private val bar: LiquidGlassTabBar, backdrop: View) : ShellPill {
    private var tabs = emptyList<PillTabBar.Tab>()
    private var syncing = false

    override val view: View
        get() = bar

    override var selectedTabId: Int = View.NO_ID
        set(value) {
            field = value
            val index = tabs.indexOfFirst { it.id == value }
            if (index >= 0 && bar.selectedIndex != index) {
                syncing = true
                bar.selectedIndex = index
                syncing = false
            }
        }

    override var onTabClickListener: ((PillTabBar.Tab) -> Boolean)? = null

    init {
        bar.enableDynamicBackground = true
        bar.backdropSource = backdrop
        // Strong, visible lens: a deep bevel that bends the content under the rim, a faint
        // spectral fringe, a lit tint so the glass reads on a black page, and a cheaper capture.
        val density = bar.resources.displayMetrics.density
        bar.adaptiveLensScale = false
        bar.bevelWidth = 22 * density
        bar.refractionHeight = 30 * density
        bar.refractionFalloff = 2f
        bar.dispersionStrength = 0.16f
        bar.enableSensorHighlight = true
        bar.glassTint = 0x22FFFFFF
        bar.downsampleScale = 3
        bar.collectFrameStats = false
        bar.onTabSelected = { index ->
            if (!syncing) {
                val tab = tabs[index]
                if (onTabClickListener?.invoke(tab) == true) {
                    selectedTabId = tab.id
                } else {
                    // Rejected (Settings opens its own screen): put the droplet back.
                    selectedTabId = selectedTabId
                }
            }
        }
    }

    override fun setTabs(tabs: List<PillTabBar.Tab>) {
        this.tabs = tabs
        val context = bar.context
        bar.setTabs(
            tabs.map {
                LiquidGlassTabBar.TabItem(
                    context.getString(it.label), AppCompatResources.getDrawable(context, it.icon)
                )
            }
        )
        selectedTabId = selectedTabId
    }
}
