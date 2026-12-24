/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.os.SystemClock
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.content.res.AppCompatResources
import androidx.appcompat.widget.ActionMenuView
import androidx.appcompat.widget.PopupMenu
import androidx.appcompat.widget.Toolbar
import androidx.core.view.children
import androidx.core.view.marginTop
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.appbar.AppBarLayout
import com.leinardi.android.speeddial.SpeedDialView
import me.zhanghai.android.files.R
import me.zhanghai.android.files.adaptive.DebugFlags
import me.zhanghai.android.files.adaptive.ScrollEdgeBlur
import me.zhanghai.android.files.adaptive.ShellHost
import me.zhanghai.android.files.adaptive.VisitedFolders
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.navigation.NavigationRootMapLiveData
import me.zhanghai.android.files.selection.SelectionBar
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.ui.BounceOverscroll
import me.zhanghai.android.files.ui.CoordinatorScrollingFrameLayout
import me.zhanghai.android.files.ui.GlassBubbles
import me.zhanghai.android.files.ui.GlassMenu
import me.zhanghai.android.files.ui.LargeTitleHeader
import me.zhanghai.android.files.ui.ListEnterMotion
import me.zhanghai.android.files.ui.RowDividerDecoration
import me.zhanghai.android.files.ui.ToolbarActionMode
import me.zhanghai.android.files.ui.ToolbarBubbles
import me.zhanghai.android.files.util.getDimensionPixelSizeByAttr
import me.zhanghai.android.files.util.getQuantityString
import me.zhanghai.android.files.util.valueCompat
import java8.nio.file.Path

/**
 * Everything the fork adds to FileListFragment: the large collapsing title, the toolbar bubbles,
 * the sidebar toggle, visited-folder tracking and talking to the shell. FileListFragment only
 * calls into this at a few points so that merges from upstream stay small.
 */
class FileListShellDelegate(
    private val fragment: FileListFragment,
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
    private lateinit var overlayToolbar: Toolbar
    private var selectionBubbles: GlassBubbles? = null
    private lateinit var speedDial: SpeedDialView
    private var historyButtons: HistoryButtons? = null
    private var lastPath: Path? = null
    private var appBarOffset = 0
    /** How far the list's frame reaches above where the app bar would otherwise put it. */
    var topOverlap = 0
        private set
    // Set on every path change: the header follows the list once the new contents are laid out.
    private var headerSyncPending = false
        set(value) {
            field = value
            headerSyncSince = SystemClock.uptimeMillis()
        }
    private var headerSyncSince = 0L
    private var skippedFrame = false

    val isHeaderSyncPending: Boolean
        get() = headerSyncPending

    /** Set while a back swipe changes the folder, as the swipe itself is the motion. */
    var skipsEnterMotion = false

    val returnsToPreviousTab: Boolean
        get() = shellHost?.returnsToPreviousTab == true

    /** Call once the fragment's toolbar is the support action bar. */
    fun attach(root: View, activity: AppCompatActivity) {
        // The view is rebuilt after a tab switch; the bubbles belong to the old one.
        glassBubbles = null
        selectionBubbles = null
        historyButtons = null
        // The selection bar lives in the shell, so it has to go when this view does.
        fragment.viewLifecycleOwner.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                // Without a selection the bar may already belong to the next tab.
                if (viewModel.selectedFiles.isNotEmpty()) {
                    shellHost?.hideSelectionBar()
                }
            }
        })
        overlayToolbar = root.findViewById(R.id.overlayToolbar)
        speedDial = root.findViewById(R.id.speedDialView)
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
        extendListUnderStatusBar(root)
        headerSyncPending = true
        appBarLayout.addOnOffsetChangedListener { _, offset -> appBarOffset = offset }
        val preDraw = ViewTreeObserver.OnPreDrawListener {
            // Skips at most one frame in a row, so a header that will not move cannot stall drawing.
            val skip = syncHeaderWithList() && !skippedFrame
            skippedFrame = skip
            !skip
        }
        recyclerView.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                v.viewTreeObserver.addOnPreDrawListener(preDraw)
            }

            override fun onViewDetachedFromWindow(v: View) {
                v.viewTreeObserver.removeOnPreDrawListener(preDraw)
            }
        })
        if (recyclerView.isAttachedToWindow) {
            recyclerView.viewTreeObserver.addOnPreDrawListener(preDraw)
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
            if (viewModel.category == null) {
                attachHistoryButtons(activity)
            }
        }
        if (viewModel.category != null) {
            // Recents is a tab, with the sidebar's button instead.
            if (viewModel.recents == null) {
                activity.supportActionBar?.setDisplayHomeAsUpEnabled(true)
                toolbar.setNavigationOnClickListener { activity.onSupportNavigateUp() }
            }
            root.findViewById<View>(R.id.breadcrumbLayout).visibility = View.GONE
            val titleBlock = root.findViewById<View>(R.id.titleBlock)
            titleBlock.updatePadding(
                bottom = (8 * titleBlock.resources.displayMetrics.density).toInt()
            )
            speedDial.visibility = View.GONE
        }
        // The search field says what the search page is.
        if (viewModel.category?.isSearch == true) {
            root.findViewById<View>(R.id.largeTitle).visibility = View.GONE
        }
    }

    /** The toolbar creates its action menu view lazily, so style the bubbles after it exists. */
    fun onMenuInflated() {
        toolbar.post {
            val glass = !DebugFlags.on("opaquebubbles")
            ToolbarBubbles.apply(toolbar, glass)
            if (glass && glassBubbles == null) {
                val screen = appBarLayout.parent as View
                screen.setBackgroundColor(
                    com.google.android.material.color.MaterialColors.getColor(
                        screen, com.google.android.material.R.attr.colorSurface
                    )
                )
                // Like the dock, the glass samples the list's frame, which holds the page colour.
                glassBubbles = GlassBubbles(toolbar, appBarLayout, contentLayout)
                selectionBubbles = GlassBubbles(overlayToolbar, appBarLayout, contentLayout)
            }
            glassBubbles?.update()
        }
    }

    fun onPathChanged(path: Path) {
        if (viewModel.pickOptions == null && viewModel.category == null) {
            VisitedFolders.record(path)
        }
        val previous = lastPath
        lastPath = path
        val direction = when {
            skipsEnterMotion -> ListEnterMotion.NONE
            previous == null || previous == path -> ListEnterMotion.FADE
            path.startsWith(previous) -> ListEnterMotion.FORWARD
            previous.startsWith(path) -> ListEnterMotion.BACK
            else -> ListEnterMotion.FADE
        }
        ListEnterMotion.setPending(recyclerView, direction)
        headerSyncPending = true
        updateTitle()
        if (previous != null && previous != path && direction != ListEnterMotion.NONE &&
            Settings.FILE_LIST_ANIMATION.valueCompat) {
            largeTitleHeader.animateTitleIn(direction)
        }
        shellHost?.expandDock()
        if (viewModel.category == null) {
            shellHost?.onFilesPathChanged(path)
        }
        // After the shell, which may just have dropped the tab to return to.
        updateHistoryButtons()
    }

    private fun attachHistoryButtons(activity: AppCompatActivity) {
        // Back is system Back, so the two can never disagree.
        historyButtons = HistoryButtons(toolbar, {
            // The tab to return to can be dropped without anything here changing, and system Back
            // with nowhere to go would leave the app.
            if (canGoBack()) {
                activity.onBackPressedDispatcher.onBackPressed()
            } else {
                updateHistoryButtons()
            }
        }, ::goForward)
        val owner = fragment.viewLifecycleOwner
        viewModel.breadcrumbLiveData.observe(owner) { updateHistoryButtons() }
        viewModel.fileViewPathLiveData.observe(owner) { updateHistoryButtons() }
    }

    private fun goForward() {
        val breadcrumbs = viewModel.breadcrumbLiveData.valueCompat
        HistoryRules.forward(breadcrumbs.paths, breadcrumbs.selectedIndex)
            ?.let { fragment.navigateTo(it) }
    }

    private fun updateHistoryButtons() {
        val buttons = historyButtons ?: return
        val breadcrumbs = viewModel.breadcrumbLiveData.value ?: return
        buttons.update(
            canGoBack(),
            HistoryRules.forward(breadcrumbs.paths, breadcrumbs.selectedIndex) != null
        )
    }

    private fun canGoBack(): Boolean =
        HistoryRules.canGoBack(
            viewModel.canNavigateUpBreadcrumb, viewModel.isFileView, returnsToPreviousTab
        )

    /** Back at the top of a folder opened from Home or Recents returns there first. */
    fun onBack(): Boolean = shellHost?.returnToPreviousTab() == true

    /** The search field takes over the toolbar, so fold the large title away while searching. */
    fun onSearchExpandedChanged(expanded: Boolean) {
        // The title only comes back where the list is at its top; see syncHeaderWithList.
        appBarLayout.setExpanded(!expanded && !recyclerView.canScrollVertically(-1), true)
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
        } else if (viewModel.category != null) {
            viewModel.category!!.title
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

    /** Undoes what [onSelectionChanged] hid, before the fragment decides what is available. */
    fun restoreSelectionMenu(menu: Menu) {
        for (index in 0 until menu.size()) {
            menu.getItem(index).isVisible = true
        }
    }

    /**
     * Gives the selection toolbar its glass and, with [useBar], moves its actions into the bar at
     * the bottom. [singleFile] is the selection when it is just one file.
     */
    fun onSelectionChanged(
        mode: ToolbarActionMode,
        count: Int,
        useBar: Boolean,
        allSelected: Boolean,
        singleFile: FileItem?
    ) {
        toolbar.animate().cancel()
        toolbar.alpha = 1f
        toolbar.visibility = View.INVISIBLE
        // The list scrolls under it like under the normal toolbar.
        overlayToolbar.background = null
        updateBubbles()
        if (!useBar) {
            shellHost?.hideSelectionBar()
            return
        }
        // With very large text the word does not fit beside "Select all"; the number does.
        mode.title = if (fragment.resources.configuration.fontScale > 1.3f) {
            count.toString()
        } else {
            fragment.getString(R.string.lf_selected_count, count)
        }
        val menu = mode.menu
        menu.findItem(R.id.action_select_all)?.apply {
            setTitle(if (allSelected) R.string.lf_deselect_all else R.string.select_all)
            setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
        }
        val context = fragment.requireContext()
        fun icon(resId: Int) = AppCompatResources.getDrawable(context, resId)!!
        fun action(id: Int, label: CharSequence? = null, iconRes: Int? = null): SelectionBar.Action {
            val item = menu.findItem(id)
            return SelectionBar.Action(
                id, label ?: item.title!!, iconRes?.let { icon(it) } ?: item.icon!!,
                item.isVisible && item.isEnabled
            )
        }
        val actions = listOf(
            action(R.id.action_share, iconRes = R.drawable.share_icon_control_normal_24dp),
            action(R.id.action_cut, fragment.getString(R.string.lf_selection_move)),
            action(R.id.action_copy),
            action(R.id.action_delete),
            SelectionBar.Action(
                R.id.lf_action_more, fragment.getString(R.string.lf_selection_more),
                icon(R.drawable.more_horizontal_icon_white_24dp), true
            )
        )
        val more = MORE_IDS.mapNotNull { id -> menu.findItem(id)?.takeIf { it.isVisible } }
            .map { it.itemId to it.title!! }
        for (id in FileItemMenu.BAR_IDS + MORE_IDS) {
            menu.findItem(id)?.isVisible = false
        }
        // "Select all" reads as words, not the toolbar's default capitals.
        overlayToolbar.post {
            overlayToolbar.children.filterIsInstance<ActionMenuView>()
                .flatMap { it.children }
                .filterIsInstance<TextView>()
                .forEach { it.isAllCaps = false }
        }
        // Nothing is created while picking out files to act on.
        speedDial.hide()
        shellHost?.showSelectionBar(actions) { anchor, id ->
            if (id == R.id.lf_action_more) {
                showMore(anchor, menu, more, singleFile)
            } else {
                menu.performIdentifierAction(id, 0)
            }
        }
    }

    /** One file has all of its own menu here; several have what works on all of them. */
    private fun showMore(
        anchor: View,
        menu: Menu,
        items: List<Pair<Int, CharSequence>>,
        singleFile: FileItem?
    ) {
        val popup = PopupMenu(anchor.context, anchor)
        val more = popup.menu
        if (singleFile != null) {
            popup.inflate(R.menu.file_item)
            FileItemMenu.prepare(more, singleFile, false, fragment.canSyncFolders)
            for (id in FileItemMenu.BAR_IDS) {
                more.findItem(id).isVisible = false
            }
            if (viewModel.category != null) {
                more.add(
                    Menu.NONE, R.id.lf_action_open_folder, Menu.NONE,
                    R.string.shell_open_containing_folder
                )
            }
            GlassMenu.show(anchor, more) { fragment.performOnSelectedFile(it.itemId, singleFile) }
            return
        }
        for ((id, title) in items) {
            more.add(Menu.NONE, id, Menu.NONE, title)
        }
        GlassMenu.show(anchor, more) { menu.performIdentifierAction(it.itemId, 0) }
    }

    fun onSelectionEnded() {
        if (toolbar.visibility != View.VISIBLE) {
            // The selection buttons fade out first, so the menu button does not land on the X.
            toolbar.alpha = 0f
            toolbar.visibility = View.VISIBLE
            toolbar.animate().alpha(1f).setStartDelay(TOOLBAR_RETURN_DELAY_MS)
                .setDuration(TOOLBAR_RETURN_MS).start()
        }
        if (viewModel.category == null && !viewModel.isSearchViewExpanded) {
            speedDial.show()
        }
        shellHost?.hideSelectionBar()
        updateBubbles()
    }

    private fun updateBubbles() {
        toolbar.post {
            glassBubbles?.update()
            selectionBubbles?.update()
        }
    }

    /** An empty list cannot be scrolled, so a title folded in the parent would stay folded. */
    fun onListEmpty() {
        headerSyncPending = false
        appBarLayout.setExpanded(true, true)
    }

    /**
     * Keeps the large title in step with the list: it may only be open while the list is at its
     * top. Otherwise rows restored to a scrolled position (going back) sit under the title, count
     * and path, and a folder opened from a folded title would never show its name. Runs before
     * each frame; returns true when it moved the header, so that frame can be skipped.
     */
    /** The list's frame reaches the top of the window, so rows blur there instead of being cut. */
    private fun extendListUnderStatusBar(root: View) {
        val frame = root.findViewById<CoordinatorScrollingFrameLayout>(R.id.contentLayout)
        val refresh = root.findViewById<SwipeRefreshLayout>(R.id.swipeRefreshLayout)
        val centered = listOf(R.id.progress, R.id.emptyView, R.id.errorText)
            .map { root.findViewById<View>(it) }
        val frameMargin = frame.marginTop
        val centeredMargins = centered.map { it.marginTop }
        val refreshEnd = refresh.progressViewEndOffset
        // The layout's margin assumes a 56dp toolbar; tablets have a taller one.
        val toolbarExcess = frame.context.getDimensionPixelSizeByAttr(
            androidx.appcompat.R.attr.actionBarSize
        ) + frameMargin
        frame.onTopInsetChanged = { inset ->
            val overlap = inset + toolbarExcess
            topOverlap = overlap
            frame.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                topMargin = frameMargin - overlap
            }
            centered.forEachIndexed { index, view ->
                view.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                    topMargin = centeredMargins[index] + overlap
                }
            }
            refresh.setProgressViewEndTarget(false, refreshEnd + overlap)
        }
        frame.requestApplyInsets()
    }

    private fun syncHeaderWithList(): Boolean {
        val range = appBarLayout.totalScrollRange
        if (range <= 0) {
            return false
        }
        val listAtTop = !recyclerView.canScrollVertically(-1)
        val collapsed = appBarOffset <= -range
        if (headerSyncPending) {
            val list = (recyclerView.adapter as? FileListAdapter)?.list
            if (list.isNullOrEmpty() || recyclerView.isLayoutRequested) {
                return false
            }
            if (viewModel.searchState.isSearching || viewModel.isSearchViewExpanded ||
                viewModel.isFileView) {
                headerSyncPending = false
                return false
            }
            // Still the previous folder's rows: wait for the new ones, but not forever.
            if (viewModel.category == null && list.first().path.parent != viewModel.currentPath &&
                SystemClock.uptimeMillis() - headerSyncSince < HEADER_SYNC_TIMEOUT_MS) {
                return false
            }
            headerSyncPending = false
            if (listAtTop == collapsed) {
                appBarLayout.setExpanded(listAtTop, false)
                return true
            }
            return false
        }
        if (!listAtTop && !collapsed &&
            recyclerView.scrollState == RecyclerView.SCROLL_STATE_IDLE) {
            appBarLayout.setExpanded(false, false)
            return true
        }
        return false
    }

    fun toggleSidebar() {
        shellHost?.toggleSidebar()
    }

    /** The paste / pick bar owns the bottom edge while it is showing. */
    fun setPillVisible(visible: Boolean) {
        shellHost?.setPillVisible(visible)
    }

    private companion object {
        const val HEADER_SYNC_TIMEOUT_MS = 3000L
        const val TOOLBAR_RETURN_DELAY_MS = 200L
        const val TOOLBAR_RETURN_MS = 150L

        val MORE_IDS = listOf(
            R.id.action_extract, R.id.action_archive, R.id.action_copy_path,
            R.id.action_pin_selected, R.id.action_favorite_selected,
            R.id.action_folder_color_selected, R.id.action_images_to_pdf, R.id.action_merge_pdfs,
            R.id.action_image_convert
        )
    }

}
