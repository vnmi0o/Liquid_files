/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.ColorInt
import androidx.appcompat.widget.Toolbar
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Observer
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.appbar.AppBarLayout
import java8.nio.file.Path
import me.zhanghai.android.files.R
import me.zhanghai.android.files.filelist.FileListFragment
import me.zhanghai.android.files.filelist.FileListViewModel
import me.zhanghai.android.files.navigation.NavigationFragment
import me.zhanghai.android.files.ui.GlassBubbles
import me.zhanghai.android.files.ui.ToolbarBubbles

/**
 * The search button of Home, placed and dressed like the one of Files. Home and Recents have no
 * search of their own: theirs opens the one on the Files screen, which covers all storage.
 */
object TabSearch {
    /**
     * Returns [screen] with the button pinned over its top end. The glass samples [screen], which
     * must hold [background], the colour of the page.
     */
    fun addButton(fragment: Fragment, screen: View, @ColorInt background: Int): View {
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
        toolbar.inflateMenu(R.menu.tab_search)
        toolbar.setOnMenuItemClickListener {
            open(fragment)
            true
        }
        toolbar.post {
            ToolbarBubbles.apply(toolbar, true)
            GlassBubbles(toolbar, appBar, screen)
        }
        return root
    }

    fun open(fragment: Fragment) {
        val activity = fragment.activity ?: return
        val host = activity as NavigationFragment.Listener
        val files = fragment.parentFragmentManager.fragments
            .filterIsInstance<FileListFragment>().firstOrNull { it !is RecentsFragment } ?: return
        val viewModel = ViewModelProvider(files)[FileListViewModel::class.java]
        // An older search outlives a tab switch, and would show its results under an empty field.
        viewModel.stopSearching()
        // Going to the folder Files is already in brings it forward and lets Back return here.
        if (viewModel.hasTrail) {
            host.navigateTo(viewModel.currentPath)
        } else {
            host.navigateToDefaultRoot()
        }
        viewModel.searchViewQuery = ""
        // After navigating, which closes any search. The Files screen opens it with its toolbar.
        viewModel.isSearchViewExpanded = true
        returnWhenClosed(activity, viewModel)
    }

    /** Closing the search leads straight back, unless the user has gone somewhere from it. */
    private fun returnWhenClosed(activity: FragmentActivity, viewModel: FileListViewModel) {
        // One for the folder shown now; any more means it has moved.
        var pathCount = 0
        val pathObserver = Observer<Path> { pathCount++ }
        viewModel.currentPathLiveData.observe(activity, pathObserver)
        viewModel.searchViewExpandedLiveData.observe(activity, object : Observer<Boolean> {
            override fun onChanged(value: Boolean) {
                if (value) {
                    return
                }
                viewModel.searchViewExpandedLiveData.removeObserver(this)
                // Posted: opening a folder from the results closes the search before it moves.
                activity.window.decorView.post {
                    viewModel.currentPathLiveData.removeObserver(pathObserver)
                    // Files waiting to be pasted keep the user on Files, to pick where.
                    if (pathCount <= 1 && !viewModel.isChoosingDestination) {
                        // False when another tab was picked in the meantime.
                        (activity as ShellHost).returnToPreviousTab()
                    }
                }
            }
        })
    }
}
