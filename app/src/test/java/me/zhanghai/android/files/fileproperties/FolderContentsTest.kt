/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.fileproperties

import org.junit.Assert.assertEquals
import org.junit.Test

class FolderContentsTest {
    @Test
    fun onlyFilesTakeUpSpace() {
        val contents = FolderContents()
        contents.add(true, 4096)
        contents.add(false, 3_000_000_000)
        contents.add(false, 5)
        assertEquals(1, contents.folderCount)
        assertEquals(2, contents.fileCount)
        assertEquals(3_000_000_005, contents.size)
    }
}
