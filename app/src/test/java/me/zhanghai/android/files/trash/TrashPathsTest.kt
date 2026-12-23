/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.trash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrashPathsTest {
    @Test
    fun ordinaryPaths_areTrashable() {
        for (path in listOf("a", "DCIM/a.jpg", ".hidden", "Android/media/x", "Androids", "a..b/c")) {
            assertTrue(path, TrashPaths.isTrashable(path))
        }
    }

    @Test
    fun theTrashAndItsContentsAreInTrash() {
        assertTrue(TrashPaths.isInTrash("/storage/emulated/0/.LiquidFilesTrash"))
        assertTrue(TrashPaths.isInTrash("/storage/1234-ABCD/.liquidfilestrash/1/files/a.jpg"))
        assertFalse(TrashPaths.isInTrash("/storage/emulated/0/.LiquidFilesTrash2/a.jpg"))
        assertFalse(TrashPaths.isInTrash("/storage/emulated/0/a.LiquidFilesTrash"))
    }

    @Test
    fun theTrashItself_isNeverTrashable() {
        assertFalse(TrashPaths.isTrashable(TrashPaths.DIRECTORY))
        assertFalse(TrashPaths.isTrashable("${TrashPaths.DIRECTORY}/1-a/files/x"))
        assertFalse(TrashPaths.isTrashable(TrashPaths.DIRECTORY.lowercase()))
    }

    @Test
    fun separateMountsAndUnsafePaths_areNotTrashable() {
        val paths = listOf(
            "Android", "Android/data", "Android/data/x", "android/OBB/x", "", "/a", "a/", "a//b",
            "../a", "a/../b", "a/.", "a\u0000b", "a\uFFFDb"
        )
        for (path in paths) {
            assertFalse(path, TrashPaths.isTrashable(path))
        }
    }

    @Test
    fun numberedName_keepsTheExtension() {
        assertEquals("a.jpg", TrashPaths.numberedName("a.jpg", 0, false))
        assertEquals("a (1).jpg", TrashPaths.numberedName("a.jpg", 1, false))
        assertEquals("a (12)", TrashPaths.numberedName("a", 12, false))
        assertEquals(".bashrc (1)", TrashPaths.numberedName(".bashrc", 1, false))
        assertEquals("a (1).tar.gz", TrashPaths.numberedName("a.tar.gz", 1, false))
        assertEquals("v1.2 (1)", TrashPaths.numberedName("v1.2", 1, true))
    }

    @Test
    fun numberedName_staysWithinTheNameLimit() {
        val name = TrashPaths.numberedName("\uD83D\uDE00".repeat(62) + "a.jpg", 1, false)
        assertTrue(name.toByteArray().size <= 255)
        assertTrue(name.endsWith(" (1).jpg"))
        // No half of a character is left at the cut.
        assertEquals(name, String(name.toByteArray()))
    }
}
