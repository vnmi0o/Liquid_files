/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.graphics.drawable.Drawable
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.IdRes
import androidx.annotation.StringRes
import androidx.appcompat.content.res.AppCompatResources
import com.example.liquidglass.LiquidGlassTabBar
import me.zhanghai.android.files.R
import me.zhanghai.android.files.sync.SyncBadgeDrawable

/** The bottom pill of the compact shell. The library draws the droplet that follows the finger. */
class ShellPill(private val bar: LiquidGlassTabBar, backdrop: View) {
    class Tab(@IdRes val id: Int, @DrawableRes val icon: Int, @StringRes val label: Int)

    private var tabs = emptyList<Tab>()
    private var syncing = false
    private var lens: GlassStyle.Lens? = null
    private var syncIcon: SyncBadgeDrawable? = null
    private val motion = LensMotion.attach(bar)

    val view: View
        get() = bar

    var selectedTabId: Int = View.NO_ID
        set(value) {
            field = value
            val index = tabs.indexOfFirst { it.id == value }
            if (index >= 0 && bar.selectedIndex != index) {
                syncing = true
                motion?.select(index) ?: run { bar.selectedIndex = index }
                syncing = false
            }
        }

    /** Return true to make the clicked tab the selected one. */
    var onTabClickListener: ((Tab) -> Boolean)? = null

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

    /** Called while a finger is on the pill, so the glass can show its lens effects. */
    fun setLensActive(active: Boolean) {
        lens?.setActive(active)
    }

    /** Hides the lens while the pill is not fully open. */
    fun setLensHidden(hidden: Boolean) {
        lens?.setHidden(hidden)
    }

    /** Makes the lens sample the pill again, after the pill was scaled and restored. */
    fun refreshLens() {
        lens?.refresh()
    }

    fun setTabs(tabs: List<Tab>) {
        this.tabs = tabs
        val context = bar.context
        bar.setTabs(
            tabs.map {
                var icon = AppCompatResources.getDrawable(context, it.icon)?.mutate()?.also { icon ->
                    icon.setTint(GlassStyle.glyphColor(bar))
                }
                if (it.id == R.id.shellTabSync && icon != null) {
                    icon = SyncBadgeDrawable(icon).also { badge -> syncIcon = badge }
                }
                LiquidGlassTabBar.TabItem(context.getString(it.label), icon)
            }
        )
        selectedTabId = selectedTabId
        capLabelSize(bar)
    }

    /** Puts a dot on the Sync tab while something waits to be accepted there. */
    fun setSyncMarked(marked: Boolean) {
        val icon = syncIcon ?: return
        icon.isMarked = marked
        findImage(bar, icon)?.contentDescription =
            if (marked) bar.context.getString(R.string.sync_tab_marked) else null
    }

    private fun findImage(view: View, drawable: Drawable): View? =
        when {
            view is ImageView -> view.takeIf { it.drawable === drawable }
            view is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull {
                findImage(view.getChildAt(it), drawable)
            }
            else -> null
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
