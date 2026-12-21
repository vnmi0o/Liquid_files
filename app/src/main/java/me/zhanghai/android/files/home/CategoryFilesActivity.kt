/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.format.DateUtils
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
import me.zhanghai.android.files.R
import me.zhanghai.android.files.adaptive.MediaFileRow
import me.zhanghai.android.files.adaptive.MediaFilesQuery
import me.zhanghai.android.files.app.AppActivity
import me.zhanghai.android.files.file.MimeType
import me.zhanghai.android.files.file.fileProviderUri
import me.zhanghai.android.files.file.guessFromPath
import me.zhanghai.android.files.ui.GlassMenu
import me.zhanghai.android.files.ui.GlassScreen
import me.zhanghai.android.files.ui.LargeTitleHeader
import me.zhanghai.android.files.util.createViewIntent
import me.zhanghai.android.files.util.extraPath
import me.zhanghai.android.files.util.getQuantityString
import me.zhanghai.android.files.util.startActivitySafe
import java.io.File

/** Every file of one Home category on the device, newest first. Tap opens the file, long-press offers its folder. */
class CategoryFilesActivity : AppActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContentView(R.layout.category_files_activity)
        val category = StorageCategory.valueOf(intent.getStringExtra(EXTRA_CATEGORY) ?: "")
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
        header.setTitle(intent.getStringExtra(EXTRA_TITLE) ?: category.name)
        val content = findViewById<View>(R.id.categoryContent)
        GlassScreen.attach(
            toolbar, appBar, content,
            MaterialColors.getColor(content, com.google.android.material.R.attr.colorSurface)
        )
        val list = findViewById<RecyclerView>(R.id.categoryList)
        val empty = findViewById<TextView>(R.id.categoryEmpty)
        val isGrid = category == StorageCategory.IMAGES || category == StorageCategory.VIDEOS
        val adapter = CategoryFilesAdapter(
            category, isGrid, { openFile(it) }, { anchor, file -> showMenu(anchor, file) }
        )
        if (isGrid) {
            val columns = (resources.configuration.screenWidthDp / CELL_WIDTH_DP)
                .coerceAtLeast(MIN_COLUMNS)
            list.layoutManager = GridLayoutManager(this, columns).apply {
                spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                    override fun getSpanSize(position: Int): Int =
                        if (adapter.getItemViewType(position) == CategoryFilesAdapter.TYPE_MONTH) {
                            columns
                        } else {
                            1
                        }
                }
            }
            val side = resources.getDimensionPixelSize(R.dimen.screen_edge_margin_minus_4dp)
            list.updatePadding(left = side, right = side)
        } else {
            list.layoutManager = LinearLayoutManager(this)
        }
        list.adapter = adapter
        val selection = CategoryClassifier.selection(category)
        if (selection == null) {
            empty.isVisible = true
            return
        }
        lifecycleScope.launch {
            // A first screenful straight away, then the whole library.
            val (firstItems, _) =
                withContext(Dispatchers.IO) { load(selection, isGrid, FIRST_PAGE) }
            adapter.submitList(firstItems)
            val (items, count) =
                withContext(Dispatchers.IO) { load(selection, isGrid, Int.MAX_VALUE) }
            adapter.submitList(items)
            empty.isVisible = count == 0
            header.setSubtitle(
                getQuantityString(R.plurals.file_list_subtitle_file_count_format, count, count)
            )
        }
    }

    /** Blocking. The list items, with month headers in a grid, and the number of files. */
    private fun load(selection: String, isGrid: Boolean, limit: Int): Pair<List<CategoryItem>, Int> {
        val files = MediaFilesQuery.load(
            applicationContext, selection, MediaFilesQuery.MODIFIED, limit, withDuration = isGrid
        )
        val items = mutableListOf<CategoryItem>()
        var month: String? = null
        for (file in files) {
            if (isGrid) {
                val label = DateUtils.formatDateTime(
                    applicationContext, file.modifiedMillis,
                    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NO_MONTH_DAY or
                        DateUtils.FORMAT_SHOW_YEAR
                )
                if (label != month) {
                    month = label
                    items += CategoryItem.Month(label)
                }
            }
            items += CategoryItem.Entry(file)
        }
        return items to files.size
    }

    private fun showMenu(anchor: View, file: MediaFileRow) {
        val menu = PopupMenu(this, anchor).menu
        menu.add(R.string.shell_open_containing_folder)
        GlassMenu.show(anchor, menu) { openFolderOf(file) }
    }

    private fun openFile(file: MediaFileRow) {
        val path = Paths.get(file.path)
        val mimeType = MimeType.guessFromPath(file.path)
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
        private const val CELL_WIDTH_DP = 130
        private const val MIN_COLUMNS = 3

        fun start(context: Context, category: StorageCategory, title: String) {
            context.startActivity(
                Intent(context, CategoryFilesActivity::class.java)
                    .putExtra(EXTRA_CATEGORY, category.name)
                    .putExtra(EXTRA_TITLE, title)
            )
        }
    }
}
