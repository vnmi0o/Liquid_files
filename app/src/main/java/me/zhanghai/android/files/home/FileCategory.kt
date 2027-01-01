/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import android.os.Environment
import android.os.Parcelable
import androidx.annotation.StringRes
import java8.nio.file.Path
import java8.nio.file.Paths
import kotlinx.parcelize.Parcelize
import me.zhanghai.android.files.R
import me.zhanghai.android.files.adaptive.LargestFilesQuery
import me.zhanghai.android.files.adaptive.MediaFilesQuery
import me.zhanghai.android.files.filelist.FileSortOptions
import me.zhanghai.android.files.filelist.FileViewType
import me.zhanghai.android.files.settings.PathSettings

/**
 * What the Files screen lists instead of a folder: the files of one [kind] from all over the
 * storage, or without a kind the biggest files. [isRecents] lists the recent files and folders.
 * With [isSearch] it is instead the search page, which lists what is found anywhere in the storage.
 */
@Parcelize
class FileCategory(
    val kind: StorageCategory?,
    val title: String,
    val isRecents: Boolean = false,
    val isSearch: Boolean = false
) : Parcelable {
    /** Null when there is nothing to list. */
    val selection: String?
        get() =
            if (kind == null) {
                LargestFilesQuery.SELECTION
            } else {
                CategoryClassifier.selection(kind)
            }

    val sortColumn: String
        get() = if (kind == null) MediaFilesQuery.SIZE else MediaFilesQuery.MODIFIED

    val limit: Int
        get() = if (kind == null) LARGEST_LIMIT else Int.MAX_VALUE

    val isMedia: Boolean
        get() = kind == StorageCategory.IMAGES || kind == StorageCategory.VIDEOS

    @get:StringRes
    val emptyTextRes: Int
        get() = if (isRecents) R.string.shell_recents_empty else R.string.category_files_empty

    /** Stands in for the current folder, which a category does not have. */
    val rootPath: Path
        get() {
            @Suppress("DEPRECATION")
            return Paths.get(Environment.getExternalStorageDirectory().path)
        }

    /**
     * Not a real folder: the view and sorting are kept under it, apart from those of folders. They
     * are filled in the first time, because without them changes go to the general settings.
     * Recents starts newest first every time: sorted any other way it no longer shows what is
     * recent, and a choice made once would stay.
     */
    fun prepareSettingsPath(): Path {
        val name = when {
            isRecents -> "RECENTS"
            isSearch -> "SEARCH"
            else -> kind?.name ?: "LARGEST"
        }
        val path = Paths.get("/lf-category/$name")
        val viewType = PathSettings.getFileListViewType(path)
        if (viewType.value == null) {
            viewType.putValue(if (isMedia) FileViewType.GRID else FileViewType.LIST)
        }
        val sortOptions = PathSettings.getFileListSortOptions(path)
        if (sortOptions.value == null || isRecents) {
            val by = if (kind == null && !isRecents) {
                FileSortOptions.By.SIZE
            } else {
                FileSortOptions.By.LAST_MODIFIED
            }
            sortOptions.putValue(FileSortOptions(by, FileSortOptions.Order.DESCENDING, false))
        }
        return path
    }

    companion object {
        private const val LARGEST_LIMIT = 200
    }
}
