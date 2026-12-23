/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import me.zhanghai.android.files.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FileItemMenuTest {
    private fun ids(
        isDirectory: Boolean = false,
        isReadOnly: Boolean = false,
        isArchivePath: Boolean = false,
        isArchiveFile: Boolean = false,
        isPicking: Boolean = false
    ): Set<Int> =
        FileItemMenu.ids(isDirectory, isReadOnly, isArchivePath, isArchiveFile, isPicking)

    @Test
    fun moreAndTheBarHoldEverythingAFileCanDo() {
        assertEquals(
            setOf(
                R.id.action_preview, R.id.action_open_with, R.id.action_rename,
                R.id.action_archive, R.id.action_copy_path, R.id.action_create_shortcut,
                R.id.action_properties
            ),
            ids() - FileItemMenu.BAR_IDS
        )
        assertTrue(ids().containsAll(FileItemMenu.BAR_IDS))
        assertTrue(R.id.action_extract in ids(isArchiveFile = true))
    }

    @Test
    fun foldersHaveTheirOwnActions() {
        val ids = ids(isDirectory = true)
        assertTrue(
            ids.containsAll(
                setOf(R.id.action_add_bookmark, R.id.action_add_favorite, R.id.action_folder_color)
            )
        )
        assertTrue(R.id.action_preview !in ids && R.id.action_share !in ids)
    }

    @Test
    fun onlyFoldersThatCanBeSyncedOfferIt() {
        fun offered(isDirectory: Boolean, canSync: Boolean, isPicking: Boolean = false) =
            R.id.action_sync_folder in
                FileItemMenu.ids(isDirectory, false, false, false, isPicking, canSync)

        assertTrue(offered(isDirectory = true, canSync = true))
        assertTrue(!offered(isDirectory = false, canSync = true))
        assertTrue(!offered(isDirectory = true, canSync = false))
        assertTrue(!offered(isDirectory = true, canSync = true, isPicking = true))
    }

    @Test
    fun nothingChangesWhatIsReadOnly() {
        val ids = ids(isReadOnly = true, isArchivePath = true)
        val changing = setOf(
            R.id.action_cut, R.id.action_delete, R.id.action_rename, R.id.action_archive
        )
        assertTrue(ids.intersect(changing).isEmpty())
        assertTrue(R.id.action_copy in ids)
    }

    @Test
    fun aPickerHasNowhereToPaste() {
        val ids = ids(isArchiveFile = true, isPicking = true)
        assertTrue(R.id.action_preview in ids)
        assertTrue(
            ids.intersect(setOf(R.id.action_cut, R.id.action_copy, R.id.action_extract)).isEmpty()
        )
    }
}
