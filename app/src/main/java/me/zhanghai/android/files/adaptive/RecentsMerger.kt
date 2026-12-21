/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

data class RecentEntry(
    val path: String,
    val isDirectory: Boolean,
    val lastActivityMillis: Long
)

/** What the Recents screen lists: everything, only folders, or only files. */
enum class RecentsMode { ALL, FOLDERS, FILES }

object RecentsMerger {
    /**
     * Merges recently changed files and recently visited folders into one list, newest first.
     * A path present in both keeps its newest entry; equal timestamps are ordered by path.
     */
    fun merge(
        files: List<RecentEntry>,
        visitedFolders: List<RecentEntry>,
        limit: Int,
        mode: RecentsMode = RecentsMode.ALL
    ): List<RecentEntry> {
        if (limit <= 0) {
            return emptyList()
        }
        val candidates = when (mode) {
            RecentsMode.ALL -> files + visitedFolders
            RecentsMode.FOLDERS -> (files + visitedFolders).filter { it.isDirectory }
            RecentsMode.FILES -> (files + visitedFolders).filter { !it.isDirectory }
        }
        val newest = HashMap<String, RecentEntry>()
        for (entry in candidates) {
            val current = newest[entry.path]
            if (current == null || entry.lastActivityMillis > current.lastActivityMillis) {
                newest[entry.path] = entry
            }
        }
        return newest.values
            .sortedWith(compareByDescending<RecentEntry> { it.lastActivityMillis }.thenBy { it.path })
            .take(limit)
    }
}
