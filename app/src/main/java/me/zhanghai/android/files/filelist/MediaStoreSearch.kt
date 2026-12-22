/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.os.CancellationSignal
import android.provider.MediaStore
import java8.nio.file.Path
import me.zhanghai.android.files.app.application
import me.zhanghai.android.files.home.PrivatePaths
import me.zhanghai.android.files.provider.linux.isLinuxPath

/**
 * A quick first answer for shared storage from the media index. It can be stale and skips what was
 * never scanned, so the walk stays the authority.
 */
object MediaStoreSearch {
    private const val MAX_ROWS = 500
    private const val DATA = MediaStore.Files.FileColumns.DATA
    private const val NAME = MediaStore.Files.FileColumns.DISPLAY_NAME

    /** Blocking. Empty for anything that isn't a shared storage folder, or when the query fails. */
    fun search(directory: Path, query: String, signal: CancellationSignal): List<Path> {
        val directoryString = directory.toString()
        if (!directory.isLinuxPath || !directoryString.startsWith("/storage/")) {
            return emptyList()
        }
        val prefix = directoryString.trimEnd('/') + "/"
        // Dot folders are mostly caches and would use up the limit; the walk still finds them.
        val selection = "$NAME LIKE ? ESCAPE '\\' AND $DATA LIKE ? ESCAPE '\\' AND " +
            "$DATA NOT LIKE '%/.%' AND ${PrivatePaths.sqlExclusion(DATA)}"
        val selectionArgs = arrayOf("%${escapeLike(query)}%", "${escapeLike(prefix)}%")
        val paths = mutableListOf<String>()
        try {
            application.contentResolver.query(
                MediaStore.Files.getContentUri("external"), arrayOf(DATA), selection, selectionArgs,
                "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC", signal
            )?.use { cursor ->
                while (paths.size < MAX_ROWS && cursor.moveToNext()) {
                    val path = cursor.getString(0) ?: continue
                    if (path.substringAfterLast('/').contains(query, true)) {
                        paths += path
                    }
                }
            }
        } catch (e: RuntimeException) {
            // Including OperationCanceledException. The walk answers either way.
            e.printStackTrace()
            return emptyList()
        }
        return SearchCandidates.order(paths, directoryString)
            .map { directory.resolve(it.substring(prefix.length)) }
    }

    private fun escapeLike(value: String): String =
        value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
}
