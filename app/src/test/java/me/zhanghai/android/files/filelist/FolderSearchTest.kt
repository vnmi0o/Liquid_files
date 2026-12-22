/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import org.junit.Assert.assertEquals
import org.junit.Test

class FolderSearchTest {
    private val root = "/storage/emulated/0"

    private fun match(query: String, vararg folders: String) =
        FolderSearch.match(folders.map { "$root/$it" }, root, query, 10)
            .map { it.removePrefix("$root/") }

    @Test
    fun match_ranksWholeNameThenStartThenWordThenAnywhere() {
        assertEquals(
            listOf("x/Cam", "Camera", "My Cam", "Scam"),
            match("cam", "Scam", "My Cam", "Camera", "x/Cam", "Music")
        )
    }

    @Test
    fun match_withSlashLooksAtThePathBelowTheRoot() {
        assertEquals(listOf("DCIM/Camera"), match("dcim/cam", "DCIM/Camera", "Camera"))
    }

    @Test
    fun match_ofNothing_isEmpty() {
        assertEquals(emptyList<String>(), match(" ", "Camera"))
    }

    @Test
    fun splitPath_separatesTheNameBeingTyped() {
        assertEquals(root to "Do", FolderSearch.splitPath("$root/Do"))
        assertEquals(root to "", FolderSearch.splitPath("$root/"))
        assertEquals("/" to "sto", FolderSearch.splitPath("/sto"))
    }

    @Test
    fun matchChildren_putsPrefixMatchesFirst() {
        assertEquals(
            listOf("/a/Docs", "/a/My Docs"),
            FolderSearch.matchChildren(listOf("/a/My Docs", "/a/Music", "/a/Docs"), "do", 10)
        )
    }

    @Test
    fun walk_skipsHiddenAndPrivateFoldersAndTheirContents() {
        val tree = mapOf(
            root to listOf("$root/.sync", "$root/Pictures", "$root/Android"),
            "$root/.sync" to listOf("$root/.sync/inside"),
            "$root/Pictures" to listOf("$root/Pictures/hiddenAlbum", "$root/Pictures/Trip"),
            "$root/Pictures/hiddenAlbum" to listOf("$root/Pictures/hiddenAlbum/secret"),
            "$root/Android" to listOf("$root/Android/data", "$root/Android/media")
        )
        var found = emptyList<String>()
        FolderSearch.walk(root, false, { tree[it].orEmpty() }, { true }) { found = it }
        assertEquals(
            listOf("$root/Pictures", "$root/Android", "$root/Pictures/Trip", "$root/Android/media"),
            found
        )
    }
}
