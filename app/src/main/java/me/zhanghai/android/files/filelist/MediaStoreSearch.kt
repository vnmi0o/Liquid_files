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
import me.zhanghai.android.files.provider.common.NameQuery
import me.zhanghai.android.files.provider.linux.isLinuxPath

/**
 * A quick first answer for shared storage from the media index. It can be stale and skips what was
 * never scanned, so the walk stays the authority.
 */
object MediaStoreSearch {
    private const val MAX_ROWS = 500
    private const val DATA = MediaStore.Files.FileColumns.DATA
    private const val NAME = MediaStore.Files.FileColumns.DISPLAY_NAME
    private const val MIME_TYPE = MediaStore.Files.FileColumns.MIME_TYPE

    /** Blocking. Empty for anything that isn't a shared storage folder, or when the query fails. */
    fun search(
        directory: Path,
        query: String,
        foldersOnly: Boolean,
        signal: CancellationSignal
    ): List<Path> {
        val directoryString = directory.toString()
        val nameQuery = NameQuery(query)
        if (!directory.isLinuxPath || !directoryString.startsWith("/storage/") ||
            nameQuery.isEmpty) {
            return emptyList()
        }
        val prefix = directoryString.trimEnd('/') + "/"
        // Asked for on their own, so that recent files can't crowd folders out of the limit.
        val folders = queryPaths(prefix, nameQuery, true, signal)
        val files = if (foldersOnly) emptyList() else queryPaths(prefix, nameQuery, false, signal)
        return listOf(folders, files)
            .flatMap { paths ->
                SearchCandidates.order(paths, directoryString)
                    .sortedBy { nameQuery.rank(it.substringAfterLast('/')) }
            }
            .distinct()
            .map { directory.resolve(it.substring(prefix.length)) }
    }

    private fun queryPaths(
        prefix: String,
        nameQuery: NameQuery,
        foldersOnly: Boolean,
        signal: CancellationSignal
    ): List<String> {
        // Dot folders are mostly caches and would use up the limit; the walk still finds them.
        var selection = nameQuery.words.joinToString("") { "$NAME LIKE ? ESCAPE '\\' AND " } +
            "$DATA LIKE ? ESCAPE '\\' AND $DATA NOT LIKE '%/.%' AND " +
            PrivatePaths.sqlExclusion(DATA)
        if (foldersOnly) {
            // Folders have no type, while unknown files have a generic one.
            selection += " AND $MIME_TYPE IS NULL"
        }
        val selectionArgs = (nameQuery.words.map { "%${escapeLike(it)}%" } +
            "${escapeLike(prefix)}%").toTypedArray()
        val paths = mutableListOf<String>()
        try {
            application.contentResolver.query(
                MediaStore.Files.getContentUri("external"), arrayOf(DATA), selection, selectionArgs,
                "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC", signal
            )?.use { cursor ->
                while (paths.size < MAX_ROWS && cursor.moveToNext()) {
                    val path = cursor.getString(0) ?: continue
                    if (nameQuery.matches(path.substringAfterLast('/'))) {
                        paths += path
                    }
                }
            }
        } catch (e: RuntimeException) {
            // Including OperationCanceledException. The walk answers either way.
            e.printStackTrace()
            return emptyList()
        }
        return paths
    }

    private fun escapeLike(value: String): String =
        value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
}
