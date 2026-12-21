/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import org.junit.Assert.assertEquals
import org.junit.Test

class RecentsMergerTest {
    private fun file(path: String, time: Long) = RecentEntry(path, false, time)

    private fun folder(path: String, time: Long) = RecentEntry(path, true, time)

    private fun paths(entries: List<RecentEntry>) = entries.map { it.path }

    @Test
    fun sortsNewestFirst_acrossFilesAndFolders() {
        val result = RecentsMerger.merge(
            files = listOf(file("/a.txt", 10), file("/c.txt", 30)),
            visitedFolders = listOf(folder("/b", 20)),
            limit = 10
        )
        assertEquals(listOf("/c.txt", "/b", "/a.txt"), paths(result))
    }

    @Test
    fun samePath_keepsNewestEntry_whenFolderIsNewer() {
        val result = RecentsMerger.merge(
            files = listOf(file("/x", 10)),
            visitedFolders = listOf(folder("/x", 50)),
            limit = 10
        )
        assertEquals(listOf(folder("/x", 50)), result)
    }

    @Test
    fun samePath_keepsNewestEntry_whenFileIsNewer() {
        val result = RecentsMerger.merge(
            files = listOf(file("/x", 90)),
            visitedFolders = listOf(folder("/x", 50)),
            limit = 10
        )
        assertEquals(listOf(file("/x", 90)), result)
    }

    @Test
    fun limit_isAppliedAfterDedupe() {
        val result = RecentsMerger.merge(
            files = listOf(file("/a", 40), file("/b", 30)),
            visitedFolders = listOf(folder("/a", 20), folder("/c", 10)),
            limit = 3
        )
        assertEquals(listOf("/a", "/b", "/c"), paths(result))
    }

    @Test
    fun limit_cutsOldestEntries() {
        val result = RecentsMerger.merge(
            files = listOf(file("/a", 1), file("/b", 2), file("/c", 3)),
            visitedFolders = emptyList(),
            limit = 2
        )
        assertEquals(listOf("/c", "/b"), paths(result))
    }

    @Test
    fun nonPositiveLimit_isEmpty() {
        val files = listOf(file("/a", 1))
        assertEquals(emptyList<RecentEntry>(), RecentsMerger.merge(files, emptyList(), 0))
        assertEquals(emptyList<RecentEntry>(), RecentsMerger.merge(files, emptyList(), -5))
    }

    @Test
    fun equalTimestamps_areOrderedByPath() {
        val result = RecentsMerger.merge(
            files = listOf(file("/b", 5), file("/a", 5)),
            visitedFolders = listOf(folder("/c", 5)),
            limit = 10
        )
        assertEquals(listOf("/a", "/b", "/c"), paths(result))
    }

    @Test
    fun noInput_isEmpty() {
        assertEquals(emptyList<RecentEntry>(), RecentsMerger.merge(emptyList(), emptyList(), 10))
    }
}

class RecentsMergerModeTest {
    private val file = RecentEntry("/a/file.txt", false, 100)
    private val newerFile = RecentEntry("/a/new.txt", false, 300)
    private val folder = RecentEntry("/a/folder", true, 200)

    @Test
    fun allShowsFilesAndFoldersNewestFirst() {
        val result = RecentsMerger.merge(listOf(file, newerFile), listOf(folder), 10, RecentsMode.ALL)
        assertEquals(listOf(newerFile, folder, file), result)
    }

    @Test
    fun foldersModeDropsFiles() {
        val result = RecentsMerger.merge(listOf(file, newerFile), listOf(folder), 10, RecentsMode.FOLDERS)
        assertEquals(listOf(folder), result)
    }

    @Test
    fun filesModeDropsFolders() {
        val result = RecentsMerger.merge(listOf(file, newerFile), listOf(folder), 10, RecentsMode.FILES)
        assertEquals(listOf(newerFile, file), result)
    }

    @Test
    fun modeStillRespectsTheLimit() {
        val result = RecentsMerger.merge(listOf(file, newerFile), listOf(folder), 1, RecentsMode.FILES)
        assertEquals(listOf(newerFile), result)
    }
}
