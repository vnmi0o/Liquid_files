/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import androidx.annotation.ColorInt
import androidx.appcompat.widget.Toolbar
import androidx.core.view.updateLayoutParams
import com.google.android.material.appbar.AppBarLayout

/** The Files screen's glass toolbar buttons for other large-title screens. */
object GlassScreen {
    /**
     * Slides [content] up under the transparent app bar and puts glass behind the toolbar's
     * buttons. The scrolling view inside [content] must pad its top by the action bar size.
     * Call once per created view, after the toolbar became the action bar.
     */
    fun attach(toolbar: Toolbar, appBar: AppBarLayout, content: View, @ColorInt background: Int) {
        content.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            topMargin = -actionBarSize(content)
        }
        val screen = appBar.parent as View
        screen.setBackgroundColor(background)
        // Like the dock, the glass samples the scrolling content, which must hold the page colour.
        content.setBackgroundColor(background)
        // The action menu view is created lazily.
        toolbar.post {
            ToolbarBubbles.apply(toolbar, true)
            GlassBubbles(toolbar, appBar, content)
        }
    }

    fun actionBarSize(view: View): Int {
        val value = TypedValue()
        view.context.theme.resolveAttribute(androidx.appcompat.R.attr.actionBarSize, value, true)
        return TypedValue.complexToDimensionPixelSize(value.data, view.resources.displayMetrics)
    }
}
