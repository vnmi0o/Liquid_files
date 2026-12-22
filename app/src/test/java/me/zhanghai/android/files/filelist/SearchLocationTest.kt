/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchLocationTest {
    private val root = "/storage/emulated/0/Download"

    private fun label(parent: String) = SearchLocation.label(parent, root, "Download")

    @Test
    fun resultInTheSearchedFolder_showsItsName() {
        assertEquals("Download", label(root))
    }

    @Test
    fun deeperResult_showsThePathBelowTheSearchedFolder() {
        assertEquals("trips/rome", label("$root/trips/rome"))
    }

    @Test
    fun subfolderWithTheSameName_isToldApartFromTheSearchedFolder() {
        assertEquals("Download/Download", label("$root/Download"))
    }

    @Test
    fun siblingWithTheSamePrefix_isNotTreatedAsInside() {
        assertEquals("${root}s", label("${root}s"))
    }

    @Test
    fun rootOfTheFileSystem_keepsRelativePaths() {
        assertEquals("system/etc", SearchLocation.label("/system/etc", "/", "/"))
        assertEquals("/", SearchLocation.label("/", "/", "/"))
    }
}
