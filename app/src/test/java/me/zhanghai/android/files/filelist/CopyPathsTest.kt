/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CopyPathsTest {
    private val primary = "/storage/emulated/0"

    @Test
    fun documentTreesHaveARealPath() {
        fun path(treeId: String, path: String) =
            CopyPaths.inExternalStorage(treeId, path, primary)
        assertEquals("$primary/Android/data/a/b.txt", path("primary:Android/data", "/a/b.txt"))
        assertEquals(primary, path("primary:", "/"))
        assertEquals("$primary/Documents/a", path("home:", "/a"))
        assertEquals("/storage/1234-5678/DCIM", path("1234-5678:DCIM", "/"))
        assertNull(path("unknown", "/a"))
    }

    @Test
    fun anArchiveIsItsOwnFile() {
        assertEquals("$primary/a.zip", CopyPaths.inArchive("$primary/a.zip", "/"))
        assertEquals("$primary/a.zip/b/c.txt", CopyPaths.inArchive("$primary/a.zip", "/b/c.txt"))
    }
}
