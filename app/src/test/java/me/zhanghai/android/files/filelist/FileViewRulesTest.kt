/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FileViewRulesTest {
    private val storage = "/storage/emulated/0"

    private fun isShown(path: String, root: String = storage, showHidden: Boolean = false) =
        FileViewRules.isShown(path, root, showHidden)

    @Test
    fun hiddenFoldersAreNotEntered() {
        assertTrue(isShown("$storage/DCIM"))
        assertFalse(isShown("$storage/DCIM/.thumbnails"))
        assertTrue(isShown("$storage/DCIM/.thumbnails", showHidden = true))
        assertFalse(isShown("$storage/.LiquidFilesTrash", showHidden = true))
    }

    @Test
    fun aHiddenFolderCanBeOpenedItself() {
        assertTrue(isShown("$storage/.config/a.txt", "$storage/.config"))
    }

    @Test
    fun otherAppsStorageOnlyFromWithin() {
        assertFalse(isShown("$storage/Android/data", showHidden = true))
        assertTrue(isShown("$storage/Android/media"))
        assertTrue(isShown("$storage/Android/data/a", "$storage/Android/data"))
    }

    @Test
    fun privateAlbumsNeverAppear() {
        assertFalse(isShown("$storage/Pictures/hiddenAlbum", showHidden = true))
    }

    @Test
    fun updatesBecomeRarer() {
        val schedule = PublishSchedule(0)
        assertFalse(schedule.isDue(0, 1000))
        assertFalse(schedule.isDue(10, 100))
        assertTrue(schedule.isDue(10, 300))
        assertFalse(schedule.isDue(100, 500))
        assertFalse(schedule.isDue(15, 5000))
        assertTrue(schedule.isDue(20, 5000))
    }
}
