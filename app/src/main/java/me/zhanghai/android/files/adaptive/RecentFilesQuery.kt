/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import me.zhanghai.android.files.home.PrivatePaths
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.util.valueCompat
import java.io.File

object RecentFilesQuery {
    private const val SELECTION =
        "${MediaStore.Files.FileColumns.MIME_TYPE} IS NOT NULL AND " +
            "${MediaStore.Files.FileColumns.DATA} IS NOT NULL"

    /** Blocking; call off the main thread. Returns an empty list without storage access. */
    fun load(context: Context, limit: Int, withSource: Boolean = false): List<RecentEntry> {
        val now = System.currentTimeMillis()
        // Asked both ways, as the index cannot sort by the later of the two times.
        val indexed = listOf(MediaFilesQuery.MODIFIED, MediaFilesQuery.ADDED).flatMap { column ->
            MediaFilesQuery.load(context, SELECTION, column, limit, withOwner = withSource)
        }.map {
            val millis = RecentActivity.timeOf(it.addedMillis, it.modifiedMillis, now)
            RecentEntry(it.path, false, millis, it.ownerPackage)
        }
        @Suppress("DEPRECATION")
        val storageRoot = Environment.getExternalStorageDirectory()
        val showHidden = Settings.FILE_LIST_SHOW_HIDDEN_FILES.valueCompat
        val others = (RecentActivity.documents(storageRoot) + TouchedFiles.entries()).filter {
            !PrivatePaths.isPrivate(it.path) &&
                (showHidden || RecentFilesFilter.isUserVisible(it.path)) && File(it.path).isFile
        }
        return RecentActivity.newest(indexed + others, limit)
    }
}
