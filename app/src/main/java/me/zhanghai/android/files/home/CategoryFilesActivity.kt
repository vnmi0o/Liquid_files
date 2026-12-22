/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.widget.TextView
import androidx.appcompat.widget.PopupMenu
import androidx.appcompat.widget.Toolbar
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.color.MaterialColors
import java8.nio.file.Paths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.zhanghai.android.fastscroll.FastScrollerBuilder
import me.zhanghai.android.fastscroll.PopupStyles
import me.zhanghai.android.files.R
import me.zhanghai.android.files.adaptive.LargestFilesQuery
import me.zhanghai.android.files.adaptive.MediaFileRow
import me.zhanghai.android.files.adaptive.MediaFilesQuery
import me.zhanghai.android.files.app.AppActivity
import me.zhanghai.android.files.file.MimeType
import me.zhanghai.android.files.file.fileProviderUri
import me.zhanghai.android.files.file.guessFromPath
import me.zhanghai.android.files.file.isApk
import me.zhanghai.android.files.preview.PreviewDialogFragment
import me.zhanghai.android.files.ui.BounceOverscroll
import me.zhanghai.android.files.ui.CoordinatorScrollingFrameLayout
import me.zhanghai.android.files.ui.GlassMenu
import me.zhanghai.android.files.ui.GlassScreen
import me.zhanghai.android.files.ui.LargeTitleHeader
import me.zhanghai.android.files.util.createViewIntent
import me.zhanghai.android.files.util.extraPath
import me.zhanghai.android.files.util.getQuantityString
import me.zhanghai.android.files.util.startActivitySafe
import java.io.File

/**
 * Every file of one Home category on the device, newest first, or without a category the biggest
 * files of any kind. Tap opens the file, long-press offers its folder.
 */
class CategoryFilesActivity : AppActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContentView(R.layout.category_files_activity)
        val category = intent.getStringExtra(EXTRA_CATEGORY)?.let { StorageCategory.valueOf(it) }
        val toolbar = findViewById<Toolbar>(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setDisplayShowTitleEnabled(false)
        val appBar = findViewById<AppBarLayout>(R.id.appBarLayout)
        val header = LargeTitleHeader(
            appBar, findViewById(R.id.toolbarFrame), findViewById(R.id.titleBlock),
            findViewById(R.id.largeTitle), findViewById(R.id.largeSubtitle),
            findViewById(R.id.breadcrumbPlaceholder)
        )
        header.setTitle(intent.getStringExtra(EXTRA_TITLE).orEmpty())
        val content = findViewById<CoordinatorScrollingFrameLayout>(R.id.categoryContent)
        val list = findViewById<RecyclerView>(R.id.categoryList)
        GlassScreen.attach(
            toolbar, appBar, content, list,
            MaterialColors.getColor(content, com.google.android.material.R.attr.colorSurface)
        )
        val empty = findViewById<TextView>(R.id.categoryEmpty)
        val isGrid = category == StorageCategory.IMAGES || category == StorageCategory.VIDEOS
        val adapter = CategoryFilesAdapter(
            category, isGrid, { openFile(it) }, { anchor, file -> showMenu(anchor, file) }
        )
        if (isGrid) {
            list.layoutManager = GridLayoutManager(this, MIN_COLUMNS).apply {
                spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                    override fun getSpanSize(position: Int): Int =
                        if (adapter.getItemViewType(position) == CategoryFilesAdapter.TYPE_MONTH) {
                            spanCount
                        } else {
                            1
                        }
                }
            }
        } else {
            list.layoutManager = LinearLayoutManager(this)
            list.addItemDecoration(CategoryDividerDecoration(this))
        }
        list.adapter = adapter
        val titleBlock = findViewById<View>(R.id.titleBlock)
        list.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft) {
                // Padding and span count cannot change in the middle of a layout pass.
                list.post { fitToWidth(list, titleBlock) }
            }
        }
        BounceOverscroll.attach(list, followers = listOf(empty))
        attachFastScroller(list, adapter, appBar, header)
        // With the large title showing, the content hangs below the screen by the title's height;
        // pad that away so the end of the list and of the scroll track stay reachable.
        appBar.addOnOffsetChangedListener { _, offset ->
            content.updatePadding(bottom = appBar.totalScrollRange + offset)
        }
        val selection = if (category == null) {
            LargestFilesQuery.SELECTION
        } else {
            CategoryClassifier.selection(category)
        }
        val sortColumn = if (category == null) MediaFilesQuery.SIZE else MediaFilesQuery.MODIFIED
        val maxFiles = if (category == null) LARGEST_LIMIT else Int.MAX_VALUE
        if (selection == null) {
            empty.isVisible = true
            return
        }
        lifecycleScope.launch {
            // A first screenful straight away, then the whole library.
            val (firstItems, _) =
                withContext(Dispatchers.IO) { load(selection, isGrid, sortColumn, FIRST_PAGE) }
            adapter.submitList(firstItems)
            val (items, count) =
                withContext(Dispatchers.IO) { load(selection, isGrid, sortColumn, maxFiles) }
            adapter.submitList(items)
            empty.isVisible = count == 0
            header.setSubtitle(
                if (category == null) {
                    getString(R.string.home_largest_files_order)
                } else {
                    getQuantityString(R.plurals.file_list_subtitle_file_count_format, count, count)
                }
            )
        }
    }

    /** Blocking. The list items, with month headers in a grid, and the number of files. */
    private fun load(
        selection: String,
        isGrid: Boolean,
        sortColumn: String,
        limit: Int
    ): Pair<List<CategoryItem>, Int> {
        val files = MediaFilesQuery.load(
            applicationContext, selection, sortColumn, limit, withDuration = isGrid
        ).distinctBy { it.path }
        val items = mutableListOf<CategoryItem>()
        var month: String? = null
        for (file in files) {
            if (isGrid) {
                val label = formatMonth(applicationContext, file.modifiedMillis)
                if (label != month) {
                    month = label
                    items += CategoryItem.Month(label)
                }
            }
            items += CategoryItem.Entry(file)
        }
        return items to files.size
    }

    /** Grids take more columns as the window widens; lists stay a readable width, centred. */
    private fun fitToWidth(list: RecyclerView, titleBlock: View) {
        val grid = list.layoutManager as? GridLayoutManager
        val side = if (grid != null) {
            resources.getDimensionPixelSize(R.dimen.screen_edge_margin_minus_4dp)
        } else {
            CategoryGridMath.sideInset(
                list.width, resources.getDimensionPixelSize(R.dimen.category_list_max_width)
            )
        }
        list.updatePadding(left = side, right = side)
        if (grid != null) {
            grid.spanCount = CategoryGridMath.columns(
                list.width - 2 * side,
                resources.getDimensionPixelSize(R.dimen.category_cell_target), MIN_COLUMNS
            )
        } else {
            titleBlock.updatePadding(left = side, right = side)
        }
    }

    private fun attachFastScroller(
        list: RecyclerView,
        adapter: CategoryFilesAdapter,
        appBar: AppBarLayout,
        header: LargeTitleHeader
    ) {
        // Dragging the thumb does not nest-scroll, so the large title is collapsed by hand.
        val helper = CategoryScrollHelper(list, adapter) { atTop ->
            if (atTop && header.collapsedFraction > 0f) {
                appBar.setExpanded(true, false)
            } else if (!atTop && header.collapsedFraction < 1f) {
                appBar.setExpanded(false, false)
            }
        }
        val fastScroller = FastScrollerBuilder(list)
            .useMd2Style()
            .setViewHelper(helper)
            .setPopupStyle {
                PopupStyles.MD2.accept(it)
                it.setTextSize(TypedValue.COMPLEX_UNIT_SP, POPUP_TEXT_SP)
            }
            .build()
        // The track stays at the window's edge, not inside the padding that centres the content.
        list.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            fastScroller.setPadding(0, list.paddingTop, 0, list.paddingBottom)
        }
    }

    private fun showMenu(anchor: View, file: MediaFileRow) {
        val menu = PopupMenu(this, anchor).menu
        menu.add(R.string.shell_open_containing_folder)
        GlassMenu.show(anchor, menu) { openFolderOf(file) }
    }

    private fun openFile(file: MediaFileRow) {
        val path = Paths.get(file.path)
        val mimeType = MimeType.guessFromPath(file.path)
        if (mimeType.isApk) {
            PreviewDialogFragment.show(path, this)
            return
        }
        val intent = path.fileProviderUri.createViewIntent(mimeType)
            .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            .apply { extraPath = path }
        startActivitySafe(intent)
    }

    private fun openFolderOf(file: MediaFileRow) {
        val folder = File(file.path).parentFile ?: return
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(Uri.fromFile(folder), "inode/directory")
            .setPackage(packageName)
        startActivitySafe(intent)
    }

    companion object {
        private const val EXTRA_CATEGORY = "category"
        private const val EXTRA_TITLE = "title"
        private const val FIRST_PAGE = 120
        private const val LARGEST_LIMIT = 200
        private const val MIN_COLUMNS = 3
        private const val POPUP_TEXT_SP = 16f

        fun start(context: Context, category: StorageCategory, title: String) {
            context.startActivity(
                Intent(context, CategoryFilesActivity::class.java)
                    .putExtra(EXTRA_CATEGORY, category.name)
                    .putExtra(EXTRA_TITLE, title)
            )
        }

        fun startLargest(context: Context, title: String) {
            context.startActivity(
                Intent(context, CategoryFilesActivity::class.java).putExtra(EXTRA_TITLE, title)
            )
        }
    }
}
