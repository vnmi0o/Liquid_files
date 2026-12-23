/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import org.junit.Assert.assertEquals
import org.junit.Test

class VisitedFolderRenameTest {
    private fun folders(vararg paths: String) = paths.map { VisitedFolder(it, 1) }

    private fun rename(folders: List<VisitedFolder>, old: String, new: String, max: Int = 50) =
        VisitedFolderRename.add(folders, old, new, max).map { it.path }

    @Test
    fun newNameIsAdded_forTheFolderAndThoseInIt() {
        assertEquals(
            listOf("/s/b/x", "/s/a/x", "/s/ab", "/s/b", "/s/a"),
            rename(folders("/s/a/x", "/s/ab", "/s/a"), "/s/a", "/s/b")
        )
    }

    @Test
    fun changeOfCase_replacesTheOldName() {
        assertEquals(listOf("/s/Work"), rename(folders("/s/work"), "/s/work", "/s/Work"))
    }

    @Test
    fun paths_areListedOnce_upToTheLimit() {
        assertEquals(
            listOf("/s/b", "/s/a"), rename(folders("/s/a", "/s/b", "/s/c"), "/s/a", "/s/b", 2)
        )
    }
}
