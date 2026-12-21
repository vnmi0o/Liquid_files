/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.color.MaterialColors

/**
 * Drives an iOS-style large title that collapses away.
 *
 * The header (large title, subtitle, breadcrumbs) is a scrolling child of the [AppBarLayout] and
 * the toolbar frame sits inside it. As the app bar scrolls this keeps the toolbar frame (which holds
 * only the action bubbles) pinned to the top of the screen and fades the large block out. There is
 * no small title: once collapsed only the floating bubbles remain.
 *
 * The app bar itself is transparent with a soft top fade so that the list can scroll under it.
 */
class LargeTitleHeader(
    private val appBarLayout: AppBarLayout,
    private val toolbarFrame: View,
    private val titleBlock: View,
    private val largeTitle: TextView,
    private val largeSubtitle: TextView,
    private val breadcrumbs: View
) {
    /** 0 = fully expanded, 1 = fully collapsed. */
    var collapsedFraction = 0f
        private set

    init {
        applyTopFade()
        appBarLayout.addOnOffsetChangedListener { _, offset -> onOffsetChanged(offset) }
        // The first layout can happen before any offset callback.
        appBarLayout.post { onOffsetChanged(appBarLayout.top.coerceAtMost(0)) }
    }

    fun setTitle(title: CharSequence) {
        largeTitle.text = title
    }

    fun setSubtitle(subtitle: CharSequence?) {
        largeSubtitle.text = subtitle
        largeSubtitle.isVisible = !subtitle.isNullOrEmpty()
    }

    fun setSubtitle(subtitleRes: Int) {
        setSubtitle(largeSubtitle.context.getString(subtitleRes))
    }

    /** Solid page colour at the very top fading to nothing, so rows slide away under the bubbles. */
    private fun applyTopFade() {
        val surface = MaterialColors.getColor(
            appBarLayout, com.google.android.material.R.attr.colorSurface
        )
        appBarLayout.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                ColorUtils.setAlphaComponent(surface, 0xF2),
                ColorUtils.setAlphaComponent(surface, 0xB0),
                ColorUtils.setAlphaComponent(surface, 0x00)
            )
        )
    }

    private fun onOffsetChanged(offset: Int) {
        // The toolbar frame lives in the scrolling header; counter-translate it so it stays put.
        toolbarFrame.translationY = -offset.toFloat()
        collapsedFraction = CollapseMath.collapsedFraction(offset, appBarLayout.totalScrollRange)
        applyFraction()
    }

    private fun applyFraction() {
        val f = collapsedFraction
        val blockAlpha = CollapseMath.blockAlpha(f)
        titleBlock.alpha = 1f
        largeTitle.alpha = blockAlpha
        largeSubtitle.alpha = blockAlpha
        breadcrumbs.alpha = CollapseMath.breadcrumbAlpha(f)
    }
}
