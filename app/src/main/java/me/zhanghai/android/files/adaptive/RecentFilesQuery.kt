/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.content.Context
import android.provider.MediaStore

object RecentFilesQuery {
    private const val SELECTION =
        "${MediaStore.Files.FileColumns.MIME_TYPE} IS NOT NULL AND " +
            "${MediaStore.Files.FileColumns.DATA} IS NOT NULL"

    /** Blocking; call off the main thread. Returns an empty list without storage access. */
    fun load(context: Context, limit: Int, withSource: Boolean = false): List<RecentEntry> =
        MediaFilesQuery.load(
            context, SELECTION, MediaFilesQuery.MODIFIED, limit, withOwner = withSource
        ).map { RecentEntry(it.path, false, it.modifiedMillis, it.ownerPackage) }
}
