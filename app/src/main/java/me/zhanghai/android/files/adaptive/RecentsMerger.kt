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

object RecentsMerger {
    /**
     * Merges recently changed files and recently visited folders into one list, newest first.
     * A path present in both keeps its newest entry; equal timestamps are ordered by path.
     */
    fun merge(
        files: List<RecentEntry>,
        visitedFolders: List<RecentEntry>,
        limit: Int
    ): List<RecentEntry> {
        if (limit <= 0) {
            return emptyList()
        }
        val newest = HashMap<String, RecentEntry>()
        for (entry in files + visitedFolders) {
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
