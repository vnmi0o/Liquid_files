/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.Menu
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.commit
import com.google.android.material.color.MaterialColors
import java8.nio.file.Path
import me.zhanghai.android.files.R
import me.zhanghai.android.files.adaptive.GlassStyle
import me.zhanghai.android.files.adaptive.ShellHost
import me.zhanghai.android.files.app.AppActivity
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.filejob.FileJobProgressCard
import me.zhanghai.android.files.filelist.FileKeys
import me.zhanghai.android.files.filelist.FileListFragment
import me.zhanghai.android.files.selection.SelectionBar
import me.zhanghai.android.files.util.putArgs

/**
 * Every file of one Home category on the device, or without a category the biggest files of any
 * kind. It is the Files screen itself, listing a [FileCategory] instead of a folder, so files are
 * selected and handled in the same way. The search page of Home and Recents is one too.
 */
class CategoryFilesActivity : AppActivity(), ShellHost {
    private lateinit var root: FrameLayout
    private lateinit var content: ViewGroup
    private lateinit var filesFragment: FileListFragment

    private var selectionBar: SelectionBar? = null
    private var isSelecting = false

    private val isSearch: Boolean
        get() = intent.getBooleanExtra(EXTRA_SEARCH, false)

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // As in the shell: a request, the system still decides.
        window.attributes = window.attributes.apply { preferredRefreshRate = HIGH_REFRESH_RATE }
        if (isSearch) {
            // The search field can ask for the keyboard before the window has focus.
            val state = if (savedInstanceState == null) {
                WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
            } else {
                WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED
            }
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or state)
        }
        setContentView(R.layout.category_files_activity)
        root = findViewById(R.id.categoryRoot)
        content = findViewById(R.id.categoryContent)
        // The glass samples this view, so it must hold the page colour.
        content.setBackgroundColor(
            MaterialColors.getColor(content, com.google.android.material.R.attr.colorSurface)
        )
        content.setOnApplyWindowInsetsListener { _, insets ->
            // A selection can be there before the first insets and layout, after a rotation.
            root.post { placeSelectionBar() }
            // The end of the list stays reachable above the bar.
            val extra = if (isSelecting) {
                resources.getDimensionPixelSize(R.dimen.pill_height) +
                    resources.getDimensionPixelSize(R.dimen.pill_margin)
            } else {
                0
            }
            insets.replaceSystemWindowInsets(
                insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                insets.systemWindowInsetRight, insets.systemWindowInsetBottom + extra
            )
        }
        root.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft) {
                root.post { placeSelectionBar() }
            }
        }

        val fragmentManager = supportFragmentManager
        if (savedInstanceState == null) {
            val kind = intent.getStringExtra(EXTRA_CATEGORY)?.let { StorageCategory.valueOf(it) }
            val category =
                FileCategory(
                    kind, intent.getStringExtra(EXTRA_TITLE).orEmpty(), isSearch = isSearch
                )
            filesFragment =
                FileListFragment().putArgs(FileListFragment.Args(Intent(), category))
            fragmentManager.commit { add(R.id.categoryContent, filesFragment) }
        } else {
            filesFragment =
                fragmentManager.findFragmentById(R.id.categoryContent) as FileListFragment
        }
        FileJobProgressCard.attach(this, root, content)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        GlassStyle.wakeAll()
        return super.dispatchTouchEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean =
        filesFragment.onKeyDown(keyCode, event) || super.onKeyDown(keyCode, event)

    override fun onKeyShortcut(keyCode: Int, event: KeyEvent): Boolean =
        filesFragment.onKeyShortcut(keyCode, event) || super.onKeyShortcut(keyCode, event)

    override fun onProvideKeyboardShortcuts(
        data: MutableList<KeyboardShortcutGroup>,
        menu: Menu?,
        deviceId: Int
    ) {
        super.onProvideKeyboardShortcuts(data, menu, deviceId)
        data.add(FileKeys.helpGroup(this, isCategory = true))
    }

    override fun showSelectionBar(
        actions: List<SelectionBar.Action>,
        onClick: (View, Int) -> Unit
    ) {
        val bar = selectionBar ?: SelectionBar(this, content).also {
            selectionBar = it
            root.addView(it.view, createSelectionBarLayoutParams())
        }
        placeSelectionBar()
        bar.bind(actions, onClick)
        if (!isSelecting) {
            isSelecting = true
            // The bar takes the bottom edge, where the search page has the keyboard.
            if (isSearch) {
                WindowCompat.getInsetsController(window, root)
                    .hide(WindowInsetsCompat.Type.ime())
            }
            content.requestApplyInsets()
        }
        bar.show()
    }

    override fun hideSelectionBar() {
        if (!isSelecting) {
            return
        }
        isSelecting = false
        selectionBar?.hide()
        content.requestApplyInsets()
    }

    private fun placeSelectionBar() {
        selectionBar?.view?.layoutParams = createSelectionBarLayoutParams()
    }

    private fun createSelectionBarLayoutParams(): FrameLayout.LayoutParams {
        val margin = resources.getDimensionPixelSize(R.dimen.pill_margin)
        val maxWidth = resources.getDimensionPixelSize(R.dimen.pill_max_width)
        val width = if (root.width - 2 * margin > maxWidth) {
            maxWidth
        } else {
            ViewGroup.LayoutParams.MATCH_PARENT
        }
        val bottomInset = ViewCompat.getRootWindowInsets(root)
            ?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
        return FrameLayout.LayoutParams(
            width, resources.getDimensionPixelSize(R.dimen.pill_height),
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        ).apply { setMargins(margin, 0, margin, margin / 4 + bottomInset) }
    }

    override fun openFile(file: FileItem) {
        filesFragment.openFile(file)
    }

    // There is no dock, sidebar or other tab here.

    override val hasSidebar: Boolean
        get() = false

    override fun toggleSidebar() {}

    override fun setPillVisible(visible: Boolean) {}

    override fun setSearchActive(active: Boolean) {}

    override fun expandDock() {}

    override val returnsToPreviousTab: Boolean
        get() = false

    override fun returnToPreviousTab(): Boolean = false

    override fun onFilesPathChanged(path: Path) {}

    companion object {
        private const val EXTRA_CATEGORY = "category"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_SEARCH = "search"
        private const val HIGH_REFRESH_RATE = 120f

        fun start(context: Context, category: StorageCategory, title: String) {
            context.startActivity(
                Intent(context, CategoryFilesActivity::class.java)
                    .putExtra(EXTRA_CATEGORY, category.name)
                    .putExtra(EXTRA_TITLE, title)
            )
        }

        fun startSearch(context: Context) {
            context.startActivity(
                Intent(context, CategoryFilesActivity::class.java)
                    .putExtra(EXTRA_TITLE, context.getString(R.string.search))
                    .putExtra(EXTRA_SEARCH, true)
            )
        }

        fun startLargest(context: Context, title: String) {
            context.startActivity(
                Intent(context, CategoryFilesActivity::class.java).putExtra(EXTRA_TITLE, title)
            )
        }
    }
}
