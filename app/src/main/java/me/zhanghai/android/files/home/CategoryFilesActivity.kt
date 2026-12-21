/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.appcompat.widget.PopupMenu
import android.widget.TextView
import androidx.appcompat.widget.Toolbar
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.zhanghai.android.files.R
import me.zhanghai.android.files.adaptive.MediaFilesQuery
import me.zhanghai.android.files.adaptive.RecentEntry
import me.zhanghai.android.files.adaptive.RecentsAdapter
import me.zhanghai.android.files.app.AppActivity
import me.zhanghai.android.files.file.MimeType
import me.zhanghai.android.files.file.fileProviderUri
import me.zhanghai.android.files.file.guessFromPath
import me.zhanghai.android.files.ui.AnchoredPopupMotion
import me.zhanghai.android.files.util.createViewIntent
import me.zhanghai.android.files.util.extraPath
import me.zhanghai.android.files.util.startActivitySafe
import java8.nio.file.Paths
import java.io.File

/** Every file of one Home category on the device, newest first. Tap opens the file, long-press offers its folder. */
class CategoryFilesActivity : AppActivity() {
    private val adapter = RecentsAdapter(
        showTitle = false,
        onLongClick = { anchor, entry -> showMenu(anchor, entry) },
        onClick = { openFile(it) }
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContentView(R.layout.category_files_activity)
        val category = StorageCategory.valueOf(intent.getStringExtra(EXTRA_CATEGORY) ?: "")
        val title = intent.getStringExtra(EXTRA_TITLE) ?: category.name
        setSupportActionBar(findViewById<Toolbar>(R.id.categoryToolbar))
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setDisplayShowTitleEnabled(false)
        findViewById<TextView>(R.id.categoryTitle).text = title
        val list = findViewById<RecyclerView>(R.id.categoryList)
        val empty = findViewById<TextView>(R.id.categoryEmpty)
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = adapter
        val selection = CategoryClassifier.selection(category)
        lifecycleScope.launch {
            val entries = withContext(Dispatchers.IO) {
                if (selection == null) {
                    emptyList()
                } else {
                    MediaFilesQuery.load(
                        applicationContext, selection, MediaFilesQuery.MODIFIED, MAX_FILES
                    ).map { RecentEntry(it.path, false, it.modifiedMillis) }
                }
            }
            adapter.submit(entries)
            empty.isVisible = entries.isEmpty()
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun showMenu(anchor: View, entry: RecentEntry) {
        PopupMenu(this, anchor).apply {
            menu.add(R.string.shell_open_containing_folder)
            setOnMenuItemClickListener {
                openFolderOf(entry)
                true
            }
            show()
        }
        AnchoredPopupMotion.animate(anchor)
    }

    private fun openFile(entry: RecentEntry) {
        val path = Paths.get(entry.path)
        val mimeType = MimeType.guessFromPath(entry.path)
        val intent = path.fileProviderUri.createViewIntent(mimeType)
            .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            .apply { extraPath = path }
        startActivitySafe(intent)
    }

    private fun openFolderOf(entry: RecentEntry) {
        val folder = File(entry.path).parentFile ?: return
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(Uri.fromFile(folder), "inode/directory")
            .setPackage(packageName)
        startActivitySafe(intent)
    }

    companion object {
        private const val EXTRA_CATEGORY = "category"
        private const val EXTRA_TITLE = "title"
        private const val MAX_FILES = 500

        fun start(context: Context, category: StorageCategory, title: String) {
            context.startActivity(
                Intent(context, CategoryFilesActivity::class.java)
                    .putExtra(EXTRA_CATEGORY, category.name)
                    .putExtra(EXTRA_TITLE, title)
            )
        }
    }
}
