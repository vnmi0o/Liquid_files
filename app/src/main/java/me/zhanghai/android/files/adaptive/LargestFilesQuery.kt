/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.content.Context
import android.provider.MediaStore

data class LargeFile(val path: String, val sizeBytes: Long)

object LargestList {
    /** The [limit] biggest files, biggest first, each path once. */
    fun top(files: List<LargeFile>, limit: Int): List<LargeFile> =
        files.groupBy { it.path }.values.map { copies -> copies.maxByOrNull { it.sizeBytes }!! }
            .sortedByDescending { it.sizeBytes }.take(limit.coerceAtLeast(0))
}

object LargestFilesQuery {
    private const val SELECTION =
        "${MediaStore.Files.FileColumns.SIZE} > 0 AND ${MediaStore.Files.FileColumns.DATA} IS NOT NULL"

    /** Blocking; call off the main thread. Returns an empty list without storage access. */
    fun load(context: Context, limit: Int): List<LargeFile> =
        LargestList.top(
            MediaFilesQuery.load(context, SELECTION, MediaFilesQuery.SIZE, limit)
                .map { LargeFile(it.path, it.sizeBytes) },
            limit
        )
}
