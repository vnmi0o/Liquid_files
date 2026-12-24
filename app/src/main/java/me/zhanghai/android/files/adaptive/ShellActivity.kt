/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import com.example.liquidglass.LiquidGlassTabBar
import com.google.android.material.appbar.AppBarLayout
import androidx.recyclerview.widget.RecyclerView
import androidx.core.widget.NestedScrollView
import androidx.core.view.children
import androidx.core.view.doOnPreDraw
import android.widget.ScrollView
import android.view.ViewConfiguration
import android.view.HapticFeedbackConstants
import android.graphics.Rect
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.Menu
import android.widget.FrameLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.OnBackPressedCallback
import androidx.annotation.RequiresApi
import androidx.core.os.bundleOf
import androidx.core.view.WindowCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.commit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.Observer
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import java8.nio.file.Path
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.zhanghai.android.files.filejob.FileJobProgressCard
import me.zhanghai.android.files.R
import me.zhanghai.android.files.app.AppActivity
import me.zhanghai.android.files.compat.recreateCompat
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.filelist.FileKeys
import me.zhanghai.android.files.filelist.KeyBindings
import me.zhanghai.android.files.filelist.KeyCommand
import me.zhanghai.android.files.filelist.FileListFragment
import me.zhanghai.android.files.navigation.NavigationFragment
import me.zhanghai.android.files.selection.SelectionBar
import me.zhanghai.android.files.settings.SettingsActivity
import me.zhanghai.android.files.sync.SyncFragment
import me.zhanghai.android.files.sync.SyncRequests
import me.zhanghai.android.files.ui.GlassMenu
import me.zhanghai.android.files.ui.ListEnterMotion
import me.zhanghai.android.files.util.createIntent
import me.zhanghai.android.files.util.putArgs
import me.zhanghai.android.files.util.startActivitySafe

/**
 * The adaptive navigation shell: a bottom pill on compact windows, a sidebar from 600dp wide,
 * hosting the Files, Home and Recents screens. It lives here so that FileListActivity, which
 * upstream also edits, stays almost identical to the original.
 */
abstract class ShellActivity : AppActivity(), ShellHost, NavigationFragment.Listener {
    private lateinit var shellRoot: ViewGroup
    private lateinit var content: ViewGroup
    private var pillTabBar: ShellPill? = null
    private var dock: DockCollapse? = null
    private var sidebar: View? = null
    private var sidebarMotion: SidebarMotion? = null

    private lateinit var filesFragment: FileListFragment
    private lateinit var homeFragment: Fragment
    private lateinit var recentsFragment: RecentsFragment
    private lateinit var syncFragment: SyncFragment

    private var selectedTabId = R.id.shellTabFiles
    private var pillVisible = true
    private var searchActive = false
    private var selectionActive = false
    private var selectionBar: SelectionBar? = null
    private var sidebarVisible = true

    private var glassEnabled = false
    private val glassObserver = Observer<Boolean> {
        if (GlassStyle.isEnabled != glassEnabled) {
            recreateCompat()
        }
    }

    /** Pick / create modes only ever show the Files screen, without any navigation chrome. */
    private val isPicking: Boolean
        get() = intent.action in PICK_ACTIONS

    override val hasSidebar: Boolean
        get() = sidebar != null && !isPicking

    private var lastAppliedTabId = View.NO_ID

    private val returnTarget = ReturnTarget<Path>()

    private val backCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            if (!returnToPreviousTab()) {
                selectTab(R.id.shellTabFiles)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Hand the navigation list its listener as soon as it is attached, including when the
        // fragment manager restores it.
        supportFragmentManager.addFragmentOnAttachListener { _, fragment ->
            if (fragment is NavigationFragment && fragment.parentFragment == null) {
                fragment.listener = this
            }
        }

        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            skipSplashExitAnimation()
        }
        requestHighRefreshRate()
        setContentView(R.layout.shell)
        shellRoot = findViewById(R.id.shellRoot)
        content = findViewById(R.id.shellContent)
        // The glass samples this view; it must hold the page colour or light mode samples nothing.
        content.setBackgroundColor(
            com.google.android.material.color.MaterialColors.getColor(
                content, com.google.android.material.R.attr.colorSurface
            )
        )
        glassEnabled = GlassStyle.isEnabled
        pillTabBar = findViewById<LiquidGlassTabBar>(R.id.pillTabBar)
            ?.let { ShellPill(it, content) }
        sidebar = findViewById(R.id.shellNav)
        sidebarMotion = sidebar?.let { SidebarMotion(it, content) }
        onBackPressedDispatcher.addCallback(this, backCallback)

        if (savedInstanceState != null) {
            selectedTabId = savedInstanceState.getInt(STATE_TAB, R.id.shellTabFiles)
            sidebarVisible = savedInstanceState.getBoolean(STATE_SIDEBAR_VISIBLE, true)
        } else {
            sidebarVisible = SidebarVisibility.isVisible
        }

        val fragmentManager = supportFragmentManager
        if (savedInstanceState == null) {
            filesFragment = FileListFragment().putArgs(FileListFragment.Args(intent))
            homeFragment = HomeFragment()
            recentsFragment = RecentsFragment()
            syncFragment = SyncFragment()
            fragmentManager.commit {
                setReorderingAllowed(true)
                add(R.id.shellContent, filesFragment, TAG_FILES)
                if (!isPicking) {
                    add(R.id.shellContent, homeFragment, TAG_HOME)
                    add(R.id.shellContent, recentsFragment, TAG_RECENTS)
                    add(R.id.shellContent, syncFragment, TAG_SYNC)
                }
                if (hasSidebar) {
                    add(R.id.shellNav, createSidebarFragment(), TAG_SIDEBAR)
                }
            }
        } else {
            filesFragment = fragmentManager.findFragmentByTag(TAG_FILES) as FileListFragment
            homeFragment = fragmentManager.findFragmentByTag(TAG_HOME) ?: HomeFragment()
            recentsFragment = fragmentManager.findFragmentByTag(TAG_RECENTS)
                as RecentsFragment? ?: RecentsFragment()
            syncFragment = fragmentManager.findFragmentByTag(TAG_SYNC) as SyncFragment?
                ?: SyncFragment()
            // The activity may have been created compact (no sidebar container) and recreated
            // wide, for example by rotating a phone; the sidebar then has never been added.
            if (hasSidebar && fragmentManager.findFragmentByTag(TAG_SIDEBAR) == null) {
                fragmentManager.commit { add(R.id.shellNav, createSidebarFragment(), TAG_SIDEBAR) }
            }
        }

        setUpPill()
        setUpInsets()
        FileJobProgressCard.attach(this, shellRoot, content)
        applySidebarVisibility(animate = false)
        applyTab(selectedTabId)
        if (!isPicking) {
            watchSyncRequests()
        }
        // Not lifecycle bound: this screen is stopped behind Settings when the switch changes.
        GlassStyle.setting.observeForever(glassObserver)
    }

    /** For the mark on the Sync tab, which has to show while another tab is open. */
    private fun watchSyncRequests() {
        SyncRequests.count.observe(this) { pillTabBar?.setSyncMarked(it > 0) }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    SyncRequests.check(applicationContext)
                    delay(SYNC_CHECK_MILLIS)
                }
            }
        }
    }

    override fun onDestroy() {
        GlassStyle.setting.removeObserver(glassObserver)
        super.onDestroy()
    }

    /** The system's exit animation keeps the drawn screen covered for a few hundred ms more. */
    @RequiresApi(Build.VERSION_CODES.S)
    private fun skipSplashExitAnimation() {
        splashScreen.setOnExitAnimationListener { splashView ->
            splashView.remove()
            // Removing it by hand can leave the system bar icons in the splash's colours.
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            val value = TypedValue()
            if (theme.resolveAttribute(android.R.attr.windowLightStatusBar, value, true)) {
                controller.isAppearanceLightStatusBars = value.data != 0
            }
            if (theme.resolveAttribute(android.R.attr.windowLightNavigationBar, value, true)) {
                controller.isAppearanceLightNavigationBars = value.data != 0
            }
        }
    }

    /** A request, not a guarantee: the system and the user's power settings still decide. */
    private fun requestHighRefreshRate() {
        val hz = DebugFlags.value("hz").toFloatOrNull() ?: HIGH_REFRESH_RATE
        val attributes = window.attributes
        attributes.preferredRefreshRate = hz
        window.attributes = attributes
    }

    private fun createSidebarFragment() =
        NavigationFragment().apply {
            arguments = bundleOf(NavigationFragment.ARG_DESTINATIONS to true)
        }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)

        outState.putInt(STATE_TAB, selectedTabId)
        outState.putBoolean(STATE_SIDEBAR_VISIBLE, sidebarVisible)
    }

    private fun setUpPill() {
        val pill = pillTabBar ?: return
        if (isPicking || DebugFlags.on("nopill")) {
            pill.view.isVisible = false
            return
        }
        val tabs = listOf(
            ShellPill.Tab(R.id.shellTabHome, R.drawable.home_icon_white_24dp,
                R.string.shell_tab_home),
            ShellPill.Tab(R.id.shellTabFiles, R.drawable.directory_icon_white_24dp,
                R.string.shell_tab_files),
            ShellPill.Tab(R.id.shellTabRecents, R.drawable.recents_icon_white_24dp,
                R.string.shell_tab_recents),
            ShellPill.Tab(R.id.shellTabSync, R.drawable.sync_icon_white_24dp,
                R.string.shell_tab_sync),
            ShellPill.Tab(R.id.shellTabSettings, R.drawable.settings_icon_white_24dp,
                R.string.shell_tab_settings)
        )
        pill.setTabs(tabs)
        pill.selectedTabId = selectedTabId
        dock = DockCollapse(shellRoot, pill, content).also {
            it.setTabs(tabs)
            it.selectedTabId = selectedTabId
        }
        pill.onTabClickListener = { tab ->
            pill.view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
            openTab(tab.id)
        }
        // Keep the content clear of the pill whenever the pill's size or visibility changes.
        pill.view.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (bottom - top != oldBottom - oldTop) {
                content.requestApplyInsets()
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun setUpInsets() {
        val pill = pillTabBar?.view
        if (pill != null) {
            val margin = resources.getDimensionPixelSize(R.dimen.pill_margin)
            // The pill floats above the navigation bar.
            shellRoot.setOnApplyWindowInsetsListener { _, insets ->
                val lp = pill.layoutParams as ViewGroup.MarginLayoutParams
                // Sits close to the gesture bar instead of floating high above it.
                val bottom = margin / 4 + insets.systemWindowInsetBottom
                if (lp.bottomMargin != bottom) {
                    lp.bottomMargin = bottom
                    pill.layoutParams = lp
                }
                insets
            }
            // The screens behind it get the pill's height added to their bottom inset.
            content.setOnApplyWindowInsetsListener { _, insets ->
                val extra = if (pill.visibility != View.GONE) pill.height + margin else 0
                insets.replaceSystemWindowInsets(
                    insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight, insets.systemWindowInsetBottom + extra
                )
            }
        }
    }

    /**
     * A tab that was asked for. Unlike a return to where one came from, Home and Recents then
     * start at their top. Asking for the open one again takes it back to its start.
     */
    private fun openTab(tabId: Int): Boolean {
        if (tabId != R.id.shellTabSettings && tabId == selectedTabId) {
            onTabReselected()
            return true
        }
        val selected = selectTab(tabId)
        val fragment = when (tabId) {
            R.id.shellTabHome -> homeFragment
            R.id.shellTabRecents -> recentsFragment
            R.id.shellTabSync -> syncFragment
            else -> null
        }
        if (selected && fragment != null) {
            // After the commit that shows it, and after it restored where it had been.
            content.post {
                val view = fragment.view ?: return@post
                view.findViewById<AppBarLayout>(R.id.appBarLayout)?.setExpanded(true, false)
                scrollToTop(view, smooth = false)
            }
        }
        return selected
    }

    private fun selectTab(tabId: Int): Boolean {
        if (tabId == R.id.shellTabSettings) {
            startActivitySafe(SettingsActivity::class.createIntent())
            // Settings is a separate screen; it never stays selected.
            return false
        }
        returnTarget.clear()
        selectedTabId = tabId
        applyTab(tabId)
        return true
    }

    private fun applyTab(tabId: Int) {
        val target = if (isPicking) {
            filesFragment
        } else {
            when (tabId) {
                R.id.shellTabHome -> homeFragment
                R.id.shellTabRecents -> recentsFragment
                R.id.shellTabSync -> syncFragment
                else -> filesFragment
            }
        }
        val managed = if (isPicking) {
            listOf(filesFragment)
        } else {
            listOf(filesFragment, homeFragment, recentsFragment, syncFragment)
        }
        // What is selected there must not wait out of sight, while its bar is still its own.
        if (target !== recentsFragment && recentsFragment.view != null) {
            recentsFragment.clearSelectedFiles()
        }
        val animate = lastAppliedTabId != tabId && lastAppliedTabId != View.NO_ID
        supportFragmentManager.commit {
            setReorderingAllowed(true)
            for (fragment in managed) {
                if (fragment === target) {
                    show(fragment)
                    setMaxLifecycle(fragment, Lifecycle.State.RESUMED)
                } else {
                    hide(fragment)
                    // Hidden screens must not resume. Home keeps a view it already has, so showing
                    // it again does not inflate it; Files and Recents must lose theirs, which
                    // their toolbar, Back handlers and selection bar go with. Before Android 11 a
                    // hidden view could take the insets from later screens.
                    val keepsView = fragment === homeFragment && fragment.view != null &&
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                    setMaxLifecycle(
                        fragment,
                        if (keepsView) Lifecycle.State.STARTED else Lifecycle.State.CREATED
                    )
                }
            }
            if (animate) {
                runOnCommit { target.view?.let { fadeIn(it) } }
            }
        }
        lastAppliedTabId = tabId
        pillTabBar?.selectedTabId = tabId
        dock?.selectedTabId = tabId
        dock?.setCollapsed(false)
        (supportFragmentManager.findFragmentByTag(TAG_SIDEBAR) as? NavigationFragment)
            ?.notifyDestinationChanged()
        updateBackEnabled()
    }

    /** Only a fade, as scaling would misplace the glass buttons. */
    private fun fadeIn(view: View) {
        view.animate().cancel()
        view.alpha = 0f
        // Start the clock after the screen's first layout, or its cost would eat the first frames.
        view.doOnPreDraw { ListEnterMotion.play(view, ListEnterMotion.FADE) }
    }

    private var lastTouchTime = 0L

    /**
     * Builds Home's view behind the open tab once the app is at rest, so that the first visit does
     * not wait for it. It then stays as if Home had been visited, which needs Android 11.
     */
    private val preloadHome = object : Runnable {
        override fun run() {
            if (isPicking || !homeFragment.isAdded || homeFragment.view != null ||
                supportFragmentManager.isStateSaved) {
                return
            }
            if (SystemClock.uptimeMillis() - lastTouchTime < PRELOAD_DELAY_MILLIS) {
                content.postDelayed(this, PRELOAD_DELAY_MILLIS)
                return
            }
            supportFragmentManager.commit {
                setMaxLifecycle(homeFragment, Lifecycle.State.STARTED)
            }
        }
    }

    private fun updateBackEnabled() {
        backCallback.isEnabled = selectedTabId != R.id.shellTabFiles || returnTarget.isArmed
    }

    // region ShellHost

    override fun toggleSidebar() {
        if (!hasSidebar) {
            return
        }
        sidebarVisible = !sidebarVisible
        SidebarVisibility.isVisible = sidebarVisible
        applySidebarVisibility(animate = true)
    }

    private fun applySidebarVisibility(animate: Boolean) {
        sidebarMotion?.setVisible(hasSidebar && sidebarVisible, animate)
    }

    override fun setPillVisible(visible: Boolean) {
        pillVisible = visible
        applyPillVisibility()
    }

    override fun setSearchActive(active: Boolean) {
        searchActive = active
        applyPillVisibility()
    }

    override fun showSelectionBar(
        actions: List<SelectionBar.Action>,
        onClick: (View, Int) -> Unit
    ) {
        val bar = selectionBar ?: SelectionBar(this, content).also {
            selectionBar = it
            shellRoot.addView(it.view, createSelectionBarLayoutParams())
        }
        bar.view.layoutParams = createSelectionBarLayoutParams()
        bar.bind(actions, onClick)
        if (!selectionActive) {
            selectionActive = true
            dock?.setCollapsed(false)
            applyPillVisibility()
        }
        bar.show()
    }

    override fun hideSelectionBar() {
        if (!selectionActive) {
            return
        }
        selectionActive = false
        selectionBar?.hide()
        applyPillVisibility()
    }

    /** Where the dock sits; beside the sidebar on wide windows. */
    private fun createSelectionBarLayoutParams(): FrameLayout.LayoutParams {
        val margin = resources.getDimensionPixelSize(R.dimen.pill_margin)
        val height = resources.getDimensionPixelSize(R.dimen.pill_height)
        val maxWidth = resources.getDimensionPixelSize(R.dimen.pill_max_width)
        val sidebarWidth = (content.layoutParams as ViewGroup.MarginLayoutParams).marginStart
        val available = shellRoot.width - sidebarWidth - 2 * margin
        val width = if (available > maxWidth) maxWidth else ViewGroup.LayoutParams.MATCH_PARENT
        val bottomInset = ViewCompat.getRootWindowInsets(shellRoot)
            ?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
        return FrameLayout.LayoutParams(width, height, Gravity.BOTTOM or Gravity.START).apply {
            marginStart = sidebarWidth + margin +
                if (width == maxWidth) (available - maxWidth) / 2 else 0
            marginEnd = margin
            bottomMargin = margin / 4 + bottomInset
        }
    }

    override fun expandDock() {
        dock?.setCollapsed(false)
    }

    private fun applyPillVisibility() {
        val pill = pillTabBar?.view ?: return
        val show = pillVisible && !searchActive && !isPicking
        pill.isVisible = show
        dock?.setHostVisible(show && !selectionActive)
        if (show && selectionActive) {
            // INVISIBLE, not GONE, so the list keeps its bottom inset under the bar.
            pill.visibility = View.INVISIBLE
        }
        content.requestApplyInsets()
    }

    override fun openFile(file: FileItem) {
        filesFragment.openFile(file)
    }

    /** Goes to the Sync tab to add [path], a folder of this device. */
    fun syncFolder(path: Path) {
        if (isPicking) {
            return
        }
        syncFragment.requestFolder(path.toFile().path)
        openTab(R.id.shellTabSync)
    }

    override val selectedDestinationId: Int
        get() = selectedTabId

    override fun selectDestination(id: Int) {
        openTab(id)
    }

    // endregion

    // region NavigationFragment.Listener

    override val currentPath: Path
        get() = filesFragment.currentPath

    override fun navigateTo(path: Path) {
        showFilesRememberingTab(path)
        filesFragment.navigateTo(path)
    }

    override fun navigateToRoot(path: Path) {
        showFilesRememberingTab(path)
        filesFragment.navigateToRoot(path)
    }

    override fun navigateToDefaultRoot() {
        showFilesRememberingTab(null)
        filesFragment.navigateToDefaultRoot()
    }

    /** Back from a folder opened on Home or Recents returns there before it goes up a level. */
    private fun showFilesRememberingTab(path: Path?) {
        val from = selectedTabId
        showFiles()
        if (from != R.id.shellTabFiles) {
            returnTarget.arm(from, path)
            updateBackEnabled()
        }
    }

    override val returnsToPreviousTab: Boolean
        get() = returnTarget.isArmed

    override fun returnToPreviousTab(): Boolean {
        val tabId = returnTarget.consume()
        if (tabId == ReturnTarget.NO_TAB) {
            return false
        }
        selectTab(tabId)
        return true
    }

    override fun onFilesPathChanged(path: Path) {
        returnTarget.onPathChanged(path)
        updateBackEnabled()
    }

    override fun observeCurrentPath(owner: LifecycleOwner, observer: (Path) -> Unit) {
        filesFragment.observeCurrentPath(owner, observer)
    }

    override fun closeNavigationDrawer() {
        // There is no drawer any more; a location tap just brings the Files screen forward.
        showFiles()
    }

    private fun showFiles() {
        if (selectedTabId != R.id.shellTabFiles) {
            selectTab(R.id.shellTabFiles)
        }
    }

    // endregion

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        lastTouchTime = SystemClock.uptimeMillis()
        GlassStyle.wakeAll()
        // A finger sliding in a menu must not read as scrolling under the dock.
        if (!GlassMenu.isOpen || event.actionMasked != MotionEvent.ACTION_MOVE) {
            dock?.onTouch(event)
        }
        val reselected = trackReselect(event)
        val handled = super.dispatchTouchEvent(event)
        if (reselected) {
            onTabReselected()
        }
        return handled
    }

    private val tapReselect by lazy {
        TapReselect(ViewConfiguration.get(this).scaledTouchSlop.toFloat())
    }

    private fun trackReselect(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val pill = pillTabBar?.view
                val bounds = Rect()
                val x = event.rawX.toInt()
                val y = event.rawY.toInt()
                val onPill = pill != null && pill.isVisible && dock?.collapsed != true &&
                    pill.getGlobalVisibleRect(bounds) && bounds.contains(x, y)
                val index = if (onPill) {
                    val mirrored = shellRoot.layoutDirection == View.LAYOUT_DIRECTION_RTL
                    val start = if (mirrored) bounds.right - x else x - bounds.left
                    (start * TAB_IDS.size / bounds.width()).coerceIn(0, TAB_IDS.size - 1)
                } else {
                    -1
                }
                tapReselect.onDown(
                    event.rawX, event.rawY, index, TAB_IDS.indexOf(selectedTabId)
                )
            }
            MotionEvent.ACTION_MOVE -> tapReselect.onMove(event.rawX, event.rawY)
            MotionEvent.ACTION_CANCEL -> tapReselect.onCancel()
            MotionEvent.ACTION_UP -> return tapReselect.onUp(event.rawX, event.rawY)
        }
        return false
    }

    /** Tapping the open tab again: Files goes back to its main folder, the others to the top. */
    private fun onTabReselected() {
        val root = when (selectedTabId) {
            R.id.shellTabHome -> homeFragment.view
            R.id.shellTabRecents -> recentsFragment.view
            R.id.shellTabSync -> syncFragment.view
            else -> {
                returnTarget.clear()
                updateBackEnabled()
                filesFragment.navigateToDefaultRoot()
                filesFragment.view
            }
        } ?: return
        pillTabBar?.view?.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        root.findViewById<AppBarLayout>(R.id.appBarLayout)?.setExpanded(true, true)
        scrollToTop(root, smooth = true)
    }

    private fun scrollToTop(view: View, smooth: Boolean) {
        when (view) {
            is RecyclerView ->
                if (smooth) view.smoothScrollToPosition(0) else view.scrollToPosition(0)
            is NestedScrollView -> if (smooth) view.smoothScrollTo(0, 0) else view.scrollTo(0, 0)
            is ScrollView -> if (smooth) view.smoothScrollTo(0, 0) else view.scrollTo(0, 0)
            is ViewGroup -> for (child in view.children) {
                scrollToTop(child, smooth)
            }
        }
    }

    override fun onResume() {
        super.onResume()

        // Settings is its own screen: the lens followed the finger there, and comes back here.
        pillTabBar?.selectedTabId = selectedTabId
        requestedTabId?.let {
            requestedTabId = null
            openTab(it)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            content.removeCallbacks(preloadHome)
            content.postDelayed(preloadHome, PRELOAD_DELAY_MILLIS)
        }
    }

    override fun onPause() {
        content.removeCallbacks(preloadHome)
        super.onPause()
    }

    // Files stays alive behind the other tabs.
    private val shownFileList: FileListFragment?
        get() = listOf(filesFragment, recentsFragment).firstOrNull { it.isResumed }

    override fun onKeyShortcut(keyCode: Int, event: KeyEvent): Boolean {
        if (runShellKey(event)) {
            return true
        }
        if (shownFileList?.onKeyShortcut(keyCode, event) == true) {
            return true
        }
        return super.onKeyShortcut(keyCode, event)
    }

    /** The keys for the tabs and the sidebar, which belong to no file list. */
    private fun runShellKey(event: KeyEvent): Boolean {
        if (isPicking) {
            return false
        }
        val tabId = when (KeyBindings.commandOf(event)) {
            KeyCommand.HOME -> R.id.shellTabHome
            KeyCommand.FILES -> R.id.shellTabFiles
            KeyCommand.RECENTS -> R.id.shellTabRecents
            KeyCommand.SYNC -> R.id.shellTabSync
            KeyCommand.SETTINGS -> R.id.shellTabSettings
            KeyCommand.SWITCH_PANE -> return switchPane()
            else -> return false
        }
        if (event.repeatCount == 0) {
            openTab(tabId)
        }
        return true
    }

    /** Moves between the sidebar and the files, which would take many presses of Tab. */
    private fun switchPane(): Boolean {
        val sidebar = sidebar ?: return false
        if (!hasSidebar || !sidebarVisible) {
            return false
        }
        if (sidebar.hasFocus()) {
            shownFileList?.focusList() ?: content.requestFocus(View.FOCUS_DOWN)
        } else {
            sidebar.requestFocus(View.FOCUS_DOWN)
        }
        return true
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (runShellKey(event)) {
            return true
        }
        if (shownFileList?.onKeyDown(keyCode, event) == true) {
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onProvideKeyboardShortcuts(
        data: MutableList<KeyboardShortcutGroup>,
        menu: Menu?,
        deviceId: Int
    ) {
        super.onProvideKeyboardShortcuts(data, menu, deviceId)
        data.add(FileKeys.helpGroup(this))
    }

    companion object {
        /** A tab asked for from another screen, opened on the way back. */
        internal var requestedTabId: Int? = null

        private const val HIGH_REFRESH_RATE = 120f
        private const val PRELOAD_DELAY_MILLIS = 1500L
        private const val SYNC_CHECK_MILLIS = 60_000L
        private val TAB_IDS = listOf(
            R.id.shellTabHome, R.id.shellTabFiles, R.id.shellTabRecents, R.id.shellTabSync,
            R.id.shellTabSettings
        )
        private const val TAG_FILES = "shell_files"
        private const val TAG_HOME = "shell_home"
        private const val TAG_RECENTS = "shell_recents"
        private const val TAG_SYNC = "shell_sync"
        private const val TAG_SIDEBAR = "shell_sidebar"
        private const val STATE_TAB = "shell_tab"
        private const val STATE_SIDEBAR_VISIBLE = "shell_sidebar_visible"

        private val PICK_ACTIONS = setOf(
            Intent.ACTION_GET_CONTENT, Intent.ACTION_OPEN_DOCUMENT, Intent.ACTION_CREATE_DOCUMENT,
            Intent.ACTION_OPEN_DOCUMENT_TREE
        )
    }
}
