/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import org.junit.Assert.assertEquals
import org.junit.Test

class RecentPathsTest {
    private val root = "/storage/emulated/0"

    private fun parent(path: String) = RecentPaths.parentLabel(path, root, "Internal storage")

    @Test
    fun name_isTheLastSegment() {
        assertEquals("report.pdf", RecentPaths.name("$root/Download/report.pdf"))
    }

    @Test
    fun name_ignoresTrailingSlash() {
        assertEquals("Download", RecentPaths.name("$root/Download/"))
    }

    @Test
    fun parentLabel_isTheContainingFolder() {
        assertEquals("Download", parent("$root/Download/report.pdf"))
    }

    @Test
    fun parentLabel_ofAFolderBelowTheRoot_isItsParent() {
        assertEquals("Download", parent("$root/Download/Books/"))
    }

    @Test
    fun parentLabel_directlyUnderTheRoot_isTheStorageLabel() {
        assertEquals("Internal storage", parent("$root/s.png"))
        assertEquals("Internal storage", parent("$root/Download"))
    }

    @Test
    fun parentLabel_atTheTop_isEmpty() {
        assertEquals("", parent("file.txt"))
    }
}
