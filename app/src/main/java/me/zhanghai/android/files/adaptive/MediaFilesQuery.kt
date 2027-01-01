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
import me.zhanghai.android.files.home.PrivatePaths
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.util.valueCompat
import java.io.File

data class MediaFileRow(
    val path: String,
    val sizeBytes: Long,
    val modifiedMillis: Long,
    val durationMillis: Long = 0,
    /** The app that made the file; null when unknown or not asked for. */
    val ownerPackage: String? = null,
    /** When it got to where it is, which a copied or synced file's changed time does not say. */
    val addedMillis: Long = 0
)

object MediaFilesQuery {
    const val SIZE = MediaStore.Files.FileColumns.SIZE
    const val MODIFIED = MediaStore.Files.FileColumns.DATE_MODIFIED
    const val ADDED = MediaStore.Files.FileColumns.DATE_ADDED
    private const val DATA = MediaStore.Files.FileColumns.DATA
    private const val OVERFETCH = 4

    /**
     * Blocking; call off the main thread. Newest or biggest first depending on [sortColumn];
     * stale entries, dot-files and other apps' private storage are skipped. Empty without access.
     */
    fun load(
        context: Context,
        selection: String,
        sortColumn: String,
        limit: Int,
        withDuration: Boolean = false,
        withOwner: Boolean = false
    ): List<MediaFileRow> {
        if (limit <= 0) {
            return emptyList()
        }
        val fetch = (limit.toLong() * OVERFETCH).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        val hasDuration = withDuration && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val hasOwner = withOwner && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val projection = listOfNotNull(
            DATA, SIZE, MODIFIED, ADDED,
            if (hasDuration) MediaStore.MediaColumns.DURATION else null,
            if (hasOwner) MediaStore.MediaColumns.OWNER_PACKAGE_NAME else null
        ).toTypedArray()
        // Same volume as the Home storage numbers (StatFs measures the primary one).
        val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Files.getContentUri("external")
        }
        val showHidden = Settings.FILE_LIST_SHOW_HIDDEN_FILES.valueCompat
        // Hidden folders must be excluded by the query itself: caches there can hold many times
        // more files than the user's own, and would fill a limited result entirely.
        val visible = "($selection) AND ${PrivatePaths.sqlExclusion(DATA)}"
        val query = if (showHidden) visible else "$visible AND $DATA NOT LIKE '%/.%'"
        val rows = mutableListOf<MediaFileRow>()
        try {
            val cursor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val args = Bundle().apply {
                    putString(ContentResolver.QUERY_ARG_SQL_SELECTION, query)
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
                    uri, projection, query, null, "$sortColumn DESC LIMIT $fetch"
                )
            }
            cursor?.use {
                val ownerIndex = if (hasOwner) {
                    it.getColumnIndex(MediaStore.MediaColumns.OWNER_PACKAGE_NAME)
                } else {
                    -1
                }
                while (it.moveToNext() && rows.size < limit) {
                    val path = it.getString(0) ?: continue
                    if (!PrivatePaths.isPrivate(path) &&
                        (showHidden || RecentFilesFilter.isUserVisible(path)) && File(path).isFile
                    ) {
                        val duration = if (hasDuration) it.getLong(4) else 0L
                        val owner = if (ownerIndex >= 0) it.getString(ownerIndex) else null
                        rows += MediaFileRow(
                            path, it.getLong(1), it.getLong(2) * 1000, duration, owner,
                            it.getLong(3) * 1000
                        )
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
