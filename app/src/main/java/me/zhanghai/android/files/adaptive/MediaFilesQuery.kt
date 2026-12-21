/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.content.ContentResolver
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.util.valueCompat
import java.io.File

data class MediaFileRow(val path: String, val sizeBytes: Long, val modifiedMillis: Long)

object MediaFilesQuery {
    const val SIZE = MediaStore.Files.FileColumns.SIZE
    const val MODIFIED = MediaStore.Files.FileColumns.DATE_MODIFIED
    private const val DATA = MediaStore.Files.FileColumns.DATA
    private const val OVERFETCH = 4

    /**
     * Blocking; call off the main thread. Newest or biggest first depending on [sortColumn];
     * stale entries, dot-files and other apps' private storage are skipped. Empty without access.
     */
    fun load(context: Context, selection: String, sortColumn: String, limit: Int): List<MediaFileRow> {
        if (limit <= 0) {
            return emptyList()
        }
        val fetch = limit * OVERFETCH
        val projection = arrayOf(DATA, SIZE, MODIFIED)
        // Same volume as the Home storage numbers (StatFs measures the primary one).
        val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Files.getContentUri("external")
        }
        val showHidden = Settings.FILE_LIST_SHOW_HIDDEN_FILES.valueCompat
        val rows = mutableListOf<MediaFileRow>()
        try {
            val cursor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val args = Bundle().apply {
                    putString(ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
                    putStringArray(ContentResolver.QUERY_ARG_SORT_COLUMNS, arrayOf(sortColumn))
                    putInt(
                        ContentResolver.QUERY_ARG_SORT_DIRECTION,
                        ContentResolver.QUERY_SORT_DIRECTION_DESCENDING
                    )
                    putInt(ContentResolver.QUERY_ARG_LIMIT, fetch)
                }
                context.contentResolver.query(uri, projection, args, null)
            } else {
                context.contentResolver.query(
                    uri, projection, selection, null, "$sortColumn DESC LIMIT $fetch"
                )
            }
            cursor?.use {
                while (it.moveToNext() && rows.size < limit) {
                    val path = it.getString(0) ?: continue
                    if ((showHidden || RecentFilesFilter.isUserVisible(path)) && File(path).isFile) {
                        rows += MediaFileRow(path, it.getLong(1), it.getLong(2) * 1000)
                    }
                }
            }
        } catch (e: SecurityException) {
            return emptyList()
        } catch (e: IllegalArgumentException) {
            return emptyList()
        } catch (e: UnsupportedOperationException) {
            return emptyList()
        }
        return rows
    }
}
