/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.view.LayoutInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.ColorInt
import androidx.annotation.MenuRes
import androidx.appcompat.widget.Toolbar
import androidx.fragment.app.Fragment
import com.google.android.material.appbar.AppBarLayout
import me.zhanghai.android.files.R
import me.zhanghai.android.files.home.CategoryFilesActivity
import me.zhanghai.android.files.ui.GlassBubbles
import me.zhanghai.android.files.ui.ToolbarBubbles

/**
 * The search button of Home and Recents, placed and dressed like the one of Files. It opens a
 * search page over the tab, which covers all storage and leaves the Files screen as it was.
 */
object TabSearch {
    /**
     * Returns [screen] with the button pinned over its top end. The glass samples [screen], which
     * must hold [background], the colour of the page.
     */
    fun addButton(
        fragment: Fragment,
        screen: View,
        @ColorInt background: Int,
        @MenuRes menu: Int = R.menu.tab_search,
        onClick: (Toolbar, MenuItem) -> Unit = { _, _ -> open(fragment) }
    ): View {
        screen.setBackgroundColor(background)
        val root = FrameLayout(screen.context)
        val appBar = LayoutInflater.from(screen.context)
            .inflate(R.layout.tab_search_bar, root, false) as AppBarLayout
        // First, so that it gets the window insets before a screen that consumes them; its
        // elevation still draws it on top.
        root.addView(appBar)
        root.addView(
            screen, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        )
        TabSidebarButton.setUp(
            fragment, appBar.findViewById(R.id.tabSidebarToolbar), appBar, screen
        )
        val toolbar = appBar.findViewById<Toolbar>(R.id.tabToolbar)
        toolbar.inflateMenu(menu)
        toolbar.setOnMenuItemClickListener {
            onClick(toolbar, it)
            true
        }
        toolbar.post {
            ToolbarBubbles.apply(toolbar, true)
            GlassBubbles(toolbar, appBar, screen)
        }
        return root
    }

    fun open(fragment: Fragment) {
        CategoryFilesActivity.startSearch(fragment.activity ?: return)
    }
}
