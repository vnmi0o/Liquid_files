/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import android.view.View
import android.widget.TextView
import androidx.appcompat.widget.Toolbar
import androidx.core.view.isVisible
import com.google.android.material.appbar.AppBarLayout

/**
 * Drives an iOS-style large title that collapses into a pinned toolbar.
 *
 * The header (large title, subtitle, breadcrumbs) is a scrolling child of the [AppBarLayout] and
 * the toolbar frame sits inside it. As the app bar scrolls this keeps the toolbar frame pinned to
 * the top of the screen, fades the large block out, and fades the toolbar's own small title in.
 */
class LargeTitleHeader(
    private val appBarLayout: AppBarLayout,
    private val toolbar: Toolbar,
    private val toolbarFrame: View,
    private val titleBlock: View,
    private val largeTitle: TextView,
    private val largeSubtitle: TextView,
    private val breadcrumbs: View
) {
    /** 0 = fully expanded, 1 = fully collapsed. */
    var collapsedFraction = 0f
        private set

    private var smallTitleView: TextView? = null

    init {
        appBarLayout.addOnOffsetChangedListener { _, offset -> onOffsetChanged(offset) }
        // The first layout can happen before any offset callback.
        appBarLayout.post { onOffsetChanged(appBarLayout.top.coerceAtMost(0)) }
    }

    fun setTitle(title: CharSequence) {
        largeTitle.text = title
        // The toolbar re-creates its title view lazily, so look it up again once it has the text.
        smallTitleView = null
        toolbar.post { applyFraction() }
    }

    fun setSubtitle(subtitle: CharSequence?) {
        largeSubtitle.text = subtitle
        largeSubtitle.isVisible = !subtitle.isNullOrEmpty()
    }

    fun setSubtitle(subtitleRes: Int) {
        setSubtitle(largeSubtitle.context.getString(subtitleRes))
    }

    private fun onOffsetChanged(offset: Int) {
        // The toolbar frame lives in the scrolling header; counter-translate it so it stays put.
        toolbarFrame.translationY = -offset.toFloat()
        val range = appBarLayout.totalScrollRange
        collapsedFraction = if (range > 0) (-offset / range.toFloat()).coerceIn(0f, 1f) else 0f
        applyFraction()
    }

    private fun applyFraction() {
        val f = collapsedFraction
        // Large block fades out in the first ~60% of the collapse, breadcrumbs a bit sooner.
        val blockAlpha = (1f - f / 0.6f).coerceIn(0f, 1f)
        titleBlock.alpha = 1f
        largeTitle.alpha = blockAlpha
        largeSubtitle.alpha = blockAlpha
        breadcrumbs.alpha = (1f - f / 0.45f).coerceIn(0f, 1f)
        // Small title fades in over the last ~40%.
        findSmallTitle()?.alpha = ((f - 0.6f) / 0.4f).coerceIn(0f, 1f)
    }

    private fun findSmallTitle(): TextView? {
        smallTitleView?.let { if (it.parent === toolbar) return it }
        val title = toolbar.title?.toString().orEmpty()
        if (title.isEmpty()) {
            return null
        }
        for (i in 0 until toolbar.childCount) {
            val child = toolbar.getChildAt(i)
            if (child is TextView && child.text?.toString() == title) {
                smallTitleView = child
                return child
            }
        }
        return null
    }
}
