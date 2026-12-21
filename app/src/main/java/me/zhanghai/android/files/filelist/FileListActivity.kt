/*
 * Copyright (c) 2018 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.transition.TransitionManager
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.commit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import java8.nio.file.Path
import me.zhanghai.android.files.R
import me.zhanghai.android.files.adaptive.HomeFragment
import me.zhanghai.android.files.adaptive.PillTabBar
import me.zhanghai.android.files.adaptive.RecentsFragment
import me.zhanghai.android.files.adaptive.ShellHost
import me.zhanghai.android.files.app.AppActivity
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.file.MimeType
import me.zhanghai.android.files.navigation.NavigationFragment
import me.zhanghai.android.files.settings.SettingsActivity
import me.zhanghai.android.files.util.createIntent
import me.zhanghai.android.files.util.extraPath
import me.zhanghai.android.files.util.putArgs
import me.zhanghai.android.files.util.startActivitySafe

class FileListActivity : AppActivity(), ShellHost, NavigationFragment.Listener {
    private lateinit var shellRoot: ViewGroup
    private lateinit var content: ViewGroup
    private var pillTabBar: PillTabBar? = null
    private var sidebar: View? = null

    private lateinit var filesFragment: FileListFragment
    private lateinit var homeFragment: Fragment
    private lateinit var recentsFragment: Fragment

    private var selectedTabId = R.id.shellTabFiles
    private var pillVisible = true
    private var sidebarVisible = true

    /** Pick / create modes only ever show the Files screen, without any navigation chrome. */
    private val isPicking: Boolean
        get() = intent.action in PICK_ACTIONS

    override val hasSidebar: Boolean
        get() = sidebar != null && !isPicking

    private val backCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            selectTab(R.id.shellTabFiles)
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

        setContentView(R.layout.shell)
        shellRoot = findViewById(R.id.shellRoot)
        content = findViewById(R.id.shellContent)
        pillTabBar = findViewById(R.id.pillTabBar)
        sidebar = findViewById(R.id.shellNav)
        onBackPressedDispatcher.addCallback(this, backCallback)

        if (savedInstanceState != null) {
            selectedTabId = savedInstanceState.getInt(STATE_TAB, R.id.shellTabFiles)
            sidebarVisible = savedInstanceState.getBoolean(STATE_SIDEBAR_VISIBLE, true)
        }

        val fragmentManager = supportFragmentManager
        if (savedInstanceState == null) {
            filesFragment = FileListFragment().putArgs(FileListFragment.Args(intent))
            homeFragment = HomeFragment()
            recentsFragment = RecentsFragment()
            fragmentManager.commit {
                setReorderingAllowed(true)
                add(R.id.shellContent, filesFragment, TAG_FILES)
                if (!isPicking) {
                    add(R.id.shellContent, homeFragment, TAG_HOME)
                    add(R.id.shellContent, recentsFragment, TAG_RECENTS)
                }
                if (hasSidebar) {
                    val sidebarFragment = NavigationFragment().apply {
                        arguments = bundleOf(NavigationFragment.ARG_DESTINATIONS to true)
                    }
                    add(R.id.shellNav, sidebarFragment, TAG_SIDEBAR)
                }
            }
        } else {
            filesFragment = fragmentManager.findFragmentByTag(TAG_FILES) as FileListFragment
            homeFragment = fragmentManager.findFragmentByTag(TAG_HOME) ?: HomeFragment()
            recentsFragment = fragmentManager.findFragmentByTag(TAG_RECENTS) ?: RecentsFragment()
        }

        setUpPill()
        setUpInsets()
        applySidebarVisibility(animate = false)
        applyTab(selectedTabId)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)

        outState.putInt(STATE_TAB, selectedTabId)
        outState.putBoolean(STATE_SIDEBAR_VISIBLE, sidebarVisible)
    }

    private fun setUpPill() {
        val pill = pillTabBar ?: return
        if (isPicking) {
            pill.isVisible = false
            return
        }
        pill.setTabs(
            listOf(
                PillTabBar.Tab(R.id.shellTabHome, R.drawable.home_icon_white_24dp,
                    R.string.shell_tab_home),
                PillTabBar.Tab(R.id.shellTabFiles, R.drawable.directory_icon_white_24dp,
                    R.string.shell_tab_files),
                PillTabBar.Tab(R.id.shellTabRecents, R.drawable.recents_icon_white_24dp,
                    R.string.shell_tab_recents),
                PillTabBar.Tab(R.id.shellTabSettings, R.drawable.settings_icon_white_24dp,
                    R.string.shell_tab_settings)
            )
        )
        pill.selectedTabId = selectedTabId
        pill.onTabClickListener = { tab -> selectTab(tab.id) }
        // Keep the content clear of the pill whenever the pill's size or visibility changes.
        pill.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (bottom - top != oldBottom - oldTop) {
                content.requestApplyInsets()
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun setUpInsets() {
        val pill = pillTabBar
        if (pill != null) {
            val margin = resources.getDimensionPixelSize(R.dimen.pill_margin)
            // The pill floats above the navigation bar.
            shellRoot.setOnApplyWindowInsetsListener { _, insets ->
                val lp = pill.layoutParams as ViewGroup.MarginLayoutParams
                val bottom = margin + insets.systemWindowInsetBottom
                if (lp.bottomMargin != bottom) {
                    lp.bottomMargin = bottom
                    pill.layoutParams = lp
                }
                insets
            }
            // The screens behind it get the pill's height added to their bottom inset.
            content.setOnApplyWindowInsetsListener { _, insets ->
                val extra = if (pill.isVisible) pill.height + margin else 0
                insets.replaceSystemWindowInsets(
                    insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight, insets.systemWindowInsetBottom + extra
                )
            }
        }
    }

    private fun selectTab(tabId: Int): Boolean {
        if (tabId == R.id.shellTabSettings) {
            startActivitySafe(SettingsActivity::class.createIntent())
            // Settings is a separate screen; it never stays selected.
            return false
        }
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
                else -> filesFragment
            }
        }
        val managed = if (isPicking) {
            listOf(filesFragment)
        } else {
            listOf(filesFragment, homeFragment, recentsFragment)
        }
        supportFragmentManager.commit {
            setReorderingAllowed(true)
            for (fragment in managed) {
                if (fragment === target) {
                    show(fragment)
                    setMaxLifecycle(fragment, Lifecycle.State.RESUMED)
                } else {
                    hide(fragment)
                    // Hidden screens must not keep their Back handlers or resume callbacks.
                    setMaxLifecycle(fragment, Lifecycle.State.CREATED)
                }
            }
        }
        pillTabBar?.selectedTabId = tabId
        (supportFragmentManager.findFragmentByTag(TAG_SIDEBAR) as? NavigationFragment)
            ?.notifyDestinationChanged()
        backCallback.isEnabled = target !== filesFragment
    }

    // region ShellHost

    override fun toggleSidebar() {
        if (!hasSidebar) {
            return
        }
        sidebarVisible = !sidebarVisible
        applySidebarVisibility(animate = true)
    }

    private fun applySidebarVisibility(animate: Boolean) {
        val sidebar = sidebar ?: return
        val visible = hasSidebar && sidebarVisible
        if (animate) {
            TransitionManager.beginDelayedTransition(shellRoot)
        }
        sidebar.isVisible = visible
        val lp = content.layoutParams as ViewGroup.MarginLayoutParams
        lp.marginStart = if (visible) sidebar.layoutParams.width else 0
        content.layoutParams = lp
    }

    override fun setPillVisible(visible: Boolean) {
        pillVisible = visible
        val pill = pillTabBar ?: return
        pill.isVisible = visible && !isPicking
        content.requestApplyInsets()
    }

    override fun openFile(file: FileItem) {
        filesFragment.openFile(file)
    }

    override val selectedDestinationId: Int
        get() = selectedTabId

    override fun selectDestination(id: Int) {
        selectTab(id)
    }

    // endregion

    // region NavigationFragment.Listener

    override val currentPath: Path
        get() = filesFragment.currentPath

    override fun navigateTo(path: Path) {
        showFiles()
        filesFragment.navigateTo(path)
    }

    override fun navigateToRoot(path: Path) {
        showFiles()
        filesFragment.navigateToRoot(path)
    }

    override fun navigateToDefaultRoot() {
        showFiles()
        filesFragment.navigateToDefaultRoot()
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

    override fun onKeyShortcut(keyCode: Int, event: KeyEvent): Boolean {
        if (filesFragment.onKeyShortcut(keyCode, event)) {
            return true
        }
        return super.onKeyShortcut(keyCode, event)
    }

    companion object {
        private const val TAG_FILES = "shell_files"
        private const val TAG_HOME = "shell_home"
        private const val TAG_RECENTS = "shell_recents"
        private const val TAG_SIDEBAR = "shell_sidebar"
        private const val STATE_TAB = "shell_tab"
        private const val STATE_SIDEBAR_VISIBLE = "shell_sidebar_visible"

        private val PICK_ACTIONS = setOf(
            Intent.ACTION_GET_CONTENT, Intent.ACTION_OPEN_DOCUMENT, Intent.ACTION_CREATE_DOCUMENT,
            Intent.ACTION_OPEN_DOCUMENT_TREE
        )

        fun createViewIntent(path: Path): Intent =
            FileListActivity::class.createIntent()
                .setAction(Intent.ACTION_VIEW)
                .apply { extraPath = path }
    }

    class OpenFileContract : ActivityResultContract<List<MimeType>, Path?>() {
        override fun createIntent(context: Context, input: List<MimeType>): Intent =
            FileListActivity::class.createIntent()
                .setAction(Intent.ACTION_OPEN_DOCUMENT)
                .setType(MimeType.ANY.value)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .putExtra(Intent.EXTRA_MIME_TYPES, input.map { it.value }.toTypedArray())

        override fun parseResult(resultCode: Int, intent: Intent?): Path? =
            if (resultCode == RESULT_OK) intent?.extraPath else null
    }

    class CreateFileContract : ActivityResultContract<Triple<MimeType, String?, Path?>, Path?>() {
        override fun createIntent(
            context: Context,
            input: Triple<MimeType, String?, Path?>
        ): Intent =
            FileListActivity::class.createIntent()
                .setAction(Intent.ACTION_CREATE_DOCUMENT)
                .setType(input.first.value)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .apply {
                    input.second?.let { putExtra(Intent.EXTRA_TITLE, it) }
                    input.third?.let { extraPath = it }
                }

        override fun parseResult(resultCode: Int, intent: Intent?): Path? =
            if (resultCode == RESULT_OK) intent?.extraPath else null
    }

    class OpenDirectoryContract : ActivityResultContract<Path?, Path?>() {
        override fun createIntent(context: Context, input: Path?): Intent =
            FileListActivity::class.createIntent()
                .setAction(Intent.ACTION_OPEN_DOCUMENT_TREE)
                .apply { input?.let { extraPath = it } }

        override fun parseResult(resultCode: Int, intent: Intent?): Path? =
            if (resultCode == RESULT_OK) intent?.extraPath else null
    }
}
