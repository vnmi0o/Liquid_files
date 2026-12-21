/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.view.View
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.AppBarLayout
import me.zhanghai.android.files.R
import me.zhanghai.android.files.adaptive.DebugFlags
import me.zhanghai.android.files.adaptive.ScrollEdgeBlur
import me.zhanghai.android.files.adaptive.ShellHost
import me.zhanghai.android.files.adaptive.VisitedFolders
import me.zhanghai.android.files.navigation.NavigationRootMapLiveData
import me.zhanghai.android.files.ui.BounceOverscroll
import me.zhanghai.android.files.ui.GlassBubbles
import me.zhanghai.android.files.ui.LargeTitleHeader
import me.zhanghai.android.files.ui.RowDividerDecoration
import me.zhanghai.android.files.ui.ToolbarBubbles
import me.zhanghai.android.files.util.getQuantityString
import me.zhanghai.android.files.util.valueCompat
import java8.nio.file.Path

/**
 * Everything the fork adds to FileListFragment: the large collapsing title, the toolbar bubbles,
 * the sidebar toggle, visited-folder tracking and talking to the shell. FileListFragment only
 * calls into this at a few points so that merges from upstream stay small.
 */
class FileListShellDelegate(
    private val fragment: Fragment,
    private val viewModelProvider: () -> FileListViewModel,
    private val updateSpanCount: () -> Unit
) {
    private val viewModel: FileListViewModel
        get() = viewModelProvider()

    private val shellHost: ShellHost?
        get() = fragment.activity as? ShellHost

    private lateinit var largeTitleHeader: LargeTitleHeader
    private lateinit var appBarLayout: AppBarLayout
    private lateinit var toolbar: Toolbar
    private lateinit var recyclerView: RecyclerView
    private lateinit var contentLayout: View
    private var glassBubbles: GlassBubbles? = null

    /** Call once the fragment's toolbar is the support action bar. */
    fun attach(root: View, activity: AppCompatActivity) {
        // The view is rebuilt after a tab switch; the bubbles belong to the old one.
        glassBubbles = null
        appBarLayout = root.findViewById(R.id.appBarLayout)
        toolbar = root.findViewById(R.id.toolbar)
        recyclerView = root.findViewById(R.id.recyclerView)
        contentLayout = root.findViewById(R.id.contentLayout)
        contentLayout.setBackgroundColor(
            com.google.android.material.color.MaterialColors.getColor(
                contentLayout, com.google.android.material.R.attr.colorSurface
            )
        )
        // The large title replaces the toolbar's own title; only the action bubbles remain.
        activity.supportActionBar?.setDisplayShowTitleEnabled(false)
        largeTitleHeader = LargeTitleHeader(
            appBarLayout, root.findViewById(R.id.toolbarFrame), root.findViewById(R.id.titleBlock),
            root.findViewById<TextView>(R.id.largeTitle),
            root.findViewById<TextView>(R.id.largeSubtitle),
            root.findViewById(R.id.breadcrumbLayout)
        )
        // Progressive blur under the status bar, inside the list's own frame so the title and
        // buttons (in the app bar above it) stay sharp.
        val blurBand = ScrollEdgeBlur.attachTop(root.findViewById(R.id.contentLayout), recyclerView)
        recyclerView.post { blurBand.refreshFromRootInsets() }
        recyclerView.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            blurBand.refreshFromRootInsets()
        }
        recyclerView.addItemDecoration(
            RowDividerDecoration(fragment.requireContext()) { viewModel.viewType == FileViewType.LIST }
        )
        // Bottom only: the top edge belongs to pull-to-refresh.
        BounceOverscroll.attach(
            recyclerView, top = false,
            followers = listOf(root.findViewById(R.id.emptyView), root.findViewById(R.id.errorText))
        )
        // The list's width changes when the sidebar is shown or hidden, so re-derive the grid
        // span count from the measured width.
        recyclerView.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft && viewModel.viewType == FileViewType.GRID) {
                updateSpanCount()
            }
        }
        if (shellHost?.hasSidebar == true) {
            toolbar.setNavigationIcon(R.drawable.menu_icon_control_normal_24dp)
            toolbar.setNavigationContentDescription(R.string.shell_toggle_sidebar)
        }
    }

    /** The toolbar creates its action menu view lazily, so style the bubbles after it exists. */
    fun onMenuInflated() {
        toolbar.post {
            val glass = !DebugFlags.on("opaquebubbles")
            ToolbarBubbles.apply(toolbar, glass)
            if (glass && glassBubbles == null) {
                // The capsule sits above the list's own frame, so it samples the whole screen.
                val screen = appBarLayout.parent as View
                screen.setBackgroundColor(
                    com.google.android.material.color.MaterialColors.getColor(
                        screen, com.google.android.material.R.attr.colorSurface
                    )
                )
                glassBubbles = GlassBubbles(toolbar, appBarLayout, screen)
            }
            glassBubbles?.update()
        }
    }

    fun onPathChanged(path: Path) {
        if (viewModel.pickOptions == null) {
            VisitedFolders.record(path)
        }
        updateTitle()
        shellHost?.expandDock()
        shellHost?.onFilesPathChanged(path)
    }

    /** Back at the top of a folder opened from Home or Recents returns there first. */
    fun onBack(): Boolean = shellHost?.returnToPreviousTab() == true

    /** The search field takes over the toolbar, so fold the large title away while searching. */
    fun onSearchExpandedChanged(expanded: Boolean) {
        appBarLayout.setExpanded(!expanded, true)
        shellHost?.setSearchActive(expanded)
    }

    /**
     * The large title is the current folder's name (or the picker's prompt); the small toolbar
     * title, which fades in as the large one collapses, shows the same text.
     */
    fun updateTitle() {
        val pickOptions = viewModel.pickOptions
        val title = if (pickOptions != null) {
            val count = if (pickOptions.allowMultiple) Int.MAX_VALUE else 1
            when (pickOptions.mode) {
                PickOptions.Mode.OPEN_FILE ->
                    fragment.getQuantityString(R.plurals.file_list_title_open_file, count)
                PickOptions.Mode.CREATE_FILE -> fragment.getString(R.string.file_list_title_create_file)
                PickOptions.Mode.OPEN_DIRECTORY ->
                    fragment.getQuantityString(R.plurals.file_list_title_open_directory, count)
            }
        } else {
            val path = viewModel.currentPath
            val name = NavigationRootMapLiveData.valueCompat[path]
                ?.getName(fragment.requireContext()) ?: path.name
            if (name.isNullOrEmpty()) fragment.getString(R.string.file_list_title) else name
        }
        fragment.requireActivity().title = title
        largeTitleHeader.setTitle(title)
    }

    fun setSubtitle(subtitle: CharSequence?) {
        largeTitleHeader.setSubtitle(subtitle)
    }

    fun setSubtitle(@StringRes subtitleRes: Int) {
        largeTitleHeader.setSubtitle(subtitleRes)
    }

    /**
     * The list's actual width in dp, which accounts for the sidebar being shown or hidden; the
     * window width is the fallback before the first layout.
     */
    fun listWidthDp(): Int {
        val width = recyclerView.width
        return if (width > 0) {
            (width / fragment.resources.displayMetrics.density).toInt()
        } else {
            fragment.resources.configuration.screenWidthDp
        }
    }

    fun toggleSidebar() {
        shellHost?.toggleSidebar()
    }

    /** The paste / pick bar owns the bottom edge while it is showing. */
    fun setPillVisible(visible: Boolean) {
        shellHost?.setPillVisible(visible)
    }
}
