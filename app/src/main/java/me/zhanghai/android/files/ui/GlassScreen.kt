/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import android.graphics.Color
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import androidx.annotation.ColorInt
import androidx.appcompat.widget.Toolbar
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.view.ViewCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import com.google.android.material.appbar.AppBarLayout
import me.zhanghai.android.files.adaptive.ScrollEdgeBlur
import me.zhanghai.android.files.util.activity

/** The Files screen's glass toolbar buttons for other large-title screens. */
object GlassScreen {
    /**
     * Slides [content] up under the transparent app bar and the status bar, where it blurs, and
     * puts glass behind the toolbar's buttons. [scroller], the scrolling view inside [content],
     * gets the matching top padding and must not clip to it.
     * Call once per created view, after the toolbar became the action bar.
     */
    fun attach(
        toolbar: Toolbar,
        appBar: AppBarLayout,
        content: CoordinatorScrollingFrameLayout,
        scroller: View,
        @ColorInt background: Int
    ) {
        val barSize = actionBarSize(content)
        val band = ScrollEdgeBlur.attachTop(content, scroller)
        val setTopInset = { inset: Int ->
            // Collapsed, the app bar ends at inset + barSize, so this puts the content at 0.
            content.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                topMargin = -(barSize + inset)
            }
            scroller.updatePadding(top = barSize + inset)
            band.setStatusBarHeight(inset)
        }
        setTopInset(0)
        content.onTopInsetChanged = setTopInset
        ViewCompat.requestApplyInsets(content)
        content.context.activity?.window?.statusBarColor = Color.TRANSPARENT
        val screen = appBar.parent as CoordinatorLayout
        screen.statusBarBackground = null
        screen.setBackgroundColor(background)
        // Like the dock, the glass samples the scrolling content, which must hold the page colour.
        content.setBackgroundColor(background)
        // The action menu view is created lazily.
        toolbar.post {
            ToolbarBubbles.apply(toolbar, true)
            GlassBubbles(toolbar, appBar, content)
        }
    }

    private fun actionBarSize(view: View): Int {
        val value = TypedValue()
        view.context.theme.resolveAttribute(androidx.appcompat.R.attr.actionBarSize, value, true)
        return TypedValue.complexToDimensionPixelSize(value.data, view.resources.displayMetrics)
    }
}
