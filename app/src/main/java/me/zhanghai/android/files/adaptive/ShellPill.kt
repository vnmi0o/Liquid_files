/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.content.res.AppCompatResources
import com.example.liquidglass.LiquidGlassTabBar

/** The bottom pill of the compact shell: either the glass tab bar or the opaque fallback. */
interface ShellPill {
    val view: View

    var selectedTabId: Int

    /** Return true to make the clicked tab the selected one. */
    var onTabClickListener: ((PillTabBar.Tab) -> Boolean)?

    fun setTabs(tabs: List<PillTabBar.Tab>)

    /** Called while a finger is on the pill, so the glass can show its lens effects. */
    fun setLensActive(active: Boolean) {}

    /** Hides the lens while the pill is not fully open. */
    fun setLensHidden(hidden: Boolean) {}

    /** Makes the lens sample the pill again, after the pill was scaled and restored. */
    fun refreshLens() {}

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
    private var lens: GlassStyle.Lens? = null
    private val motion = LensMotion.attach(bar)

    override val view: View
        get() = bar

    override var selectedTabId: Int = View.NO_ID
        set(value) {
            field = value
            val index = tabs.indexOfFirst { it.id == value }
            if (index >= 0 && bar.selectedIndex != index) {
                syncing = true
                motion?.select(index) ?: run { bar.selectedIndex = index }
                syncing = false
            }
        }

    override var onTabClickListener: ((PillTabBar.Tab) -> Boolean)? = null

    init {
        bar.enableDynamicBackground = true
        bar.backdropSource = backdrop
        GlassStyle.applyNav(bar, backdrop)
        lens = GlassStyle.tuneDroplet(bar)
        GlassStyle.lift(bar)
        if (!GlassStyle.isNight(bar)) {
            bar.viewTreeObserver.addOnGlobalLayoutListener {
                GlassStyle.recolorGlyphs(bar, GlassStyle.glyphColor(bar))
            }
        }
        bar.onTabSelected = { index ->
            if (!syncing) {
                val tab = tabs[index]
                if (onTabClickListener?.invoke(tab) == true) {
                    selectedTabId = tab.id
                }
            }
        }
    }

    override fun setLensActive(active: Boolean) {
        lens?.setActive(active)
    }

    override fun setLensHidden(hidden: Boolean) {
        lens?.setHidden(hidden)
    }

    override fun refreshLens() {
        lens?.refresh()
    }

    override fun setTabs(tabs: List<PillTabBar.Tab>) {
        this.tabs = tabs
        val context = bar.context
        bar.setTabs(
            tabs.map {
                LiquidGlassTabBar.TabItem(
                    context.getString(it.label),
                    AppCompatResources.getDrawable(context, it.icon)?.mutate()?.also { icon ->
                        icon.setTint(GlassStyle.glyphColor(bar))
                    }
                )
            }
        )
        selectedTabId = selectedTabId
        capLabelSize(bar)
    }

    /** The bar has a fixed height, so large font settings may only grow its labels so far. */
    private fun capLabelSize(view: View) {
        if (view is TextView) {
            val max = MAX_LABEL_DP * view.resources.displayMetrics.density
            if (view.textSize > max) {
                view.setTextSize(TypedValue.COMPLEX_UNIT_PX, max)
            }
        } else if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                capLabelSize(view.getChildAt(index))
            }
        }
    }

    private companion object {
        const val MAX_LABEL_DP = 14f
    }
}
