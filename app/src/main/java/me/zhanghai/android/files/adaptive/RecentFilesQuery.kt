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
import java.io.File

object RecentFilesQuery {
    private const val OVERFETCH = 4

    /** Blocking; call off the main thread. Returns an empty list without storage access. */
    fun load(context: Context, limit: Int): List<RecentEntry> {
        if (limit <= 0) {
            return emptyList()
        }
        val fetch = limit * OVERFETCH
        val columns = MediaStore.Files.FileColumns.DATA to MediaStore.Files.FileColumns.DATE_MODIFIED
        val projection = arrayOf(columns.first, columns.second)
        val selection =
            "${MediaStore.Files.FileColumns.MIME_TYPE} IS NOT NULL AND ${columns.first} IS NOT NULL"
        val uri = MediaStore.Files.getContentUri("external")
        val entries = mutableListOf<RecentEntry>()
        try {
            val cursor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val args = Bundle().apply {
                    putString(ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
                    putStringArray(ContentResolver.QUERY_ARG_SORT_COLUMNS, arrayOf(columns.second))
                    putInt(
                        ContentResolver.QUERY_ARG_SORT_DIRECTION,
                        ContentResolver.QUERY_SORT_DIRECTION_DESCENDING
                    )
                    putInt(ContentResolver.QUERY_ARG_LIMIT, fetch)
                }
                context.contentResolver.query(uri, projection, args, null)
            } else {
                context.contentResolver.query(
                    uri, projection, selection, null, "${columns.second} DESC LIMIT $fetch"
                )
            }
            cursor?.use {
                while (it.moveToNext() && entries.size < limit) {
                    val path = it.getString(0) ?: continue
                    if (RecentFilesFilter.isUserVisible(path) && File(path).isFile) {
                        entries += RecentEntry(path, false, it.getLong(1) * 1000)
                    }
                }
            }
        } catch (e: SecurityException) {
            return emptyList()
        }
        return entries
    }
}
