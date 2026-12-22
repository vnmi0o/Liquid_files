/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentFolderFilterTest {
    private val root = "/storage/emulated/0"

    private fun isListable(path: String) = RecentFolderFilter.isListable(path, root)

    private fun filtered(
        vararg paths: String,
        showHidden: Boolean = false,
        children: Map<String, Array<String>>
    ): List<String> =
        RecentFolderFilter.filter(
            paths.map { RecentEntry(it, true, 0) }, root, showHidden
        ) { children[it] }.map { it.path }

    @Test
    fun foldersInsideStorage_areListable() {
        assertTrue(isListable("$root/Download"))
        assertTrue(isListable("$root/DCIM/Camera"))
        assertTrue(isListable("/storage/1A2B-3C4D/Music"))
        assertTrue(isListable("/storage/self/primary/Download"))
        assertTrue(isListable("/sdcard/Download"))
    }

    @Test
    fun storageRootsAndTheirParents_areNotListable() {
        listOf(
            "/", "/storage", "/storage/emulated", root, "$root/", "/storage/self",
            "/storage/self/primary", "/storage/1A2B-3C4D", "/sdcard"
        ).forEach { assertFalse(it, isListable(it)) }
    }

    @Test
    fun rootOnlyPlaces_areNotListable() {
        listOf(
            "/data/user/0", "/mnt/user/0", "/system/app", "/storage/emulated/10/Download",
            "$root/Android/data", "$root/Android/obb/com.x", "$root/../../../data"
        ).forEach { assertFalse(it, isListable(it)) }
    }

    @Test
    fun missingAndEmptyFolders_areDropped() {
        val children = mapOf(
            "$root/Full" to arrayOf("a.txt"),
            "$root/Empty" to arrayOf<String>()
        )
        assertEquals(
            listOf("$root/Full"),
            filtered("$root/Full", "$root/Empty", "$root/Gone", root, children = children)
        )
    }

    @Test
    fun foldersWithOnlyHiddenFiles_countAsEmptyUnlessHiddenFilesAreShown() {
        val children = mapOf("$root/Sync" to arrayOf(".stfolder"))
        assertEquals(emptyList<String>(), filtered("$root/Sync", children = children))
        assertEquals(
            listOf("$root/Sync"),
            filtered("$root/Sync", showHidden = true, children = children)
        )
    }

    @Test
    fun galleryHiddenAlbum_neverShows() {
        val children = mapOf(
            "$root/Pictures" to arrayOf("hiddenAlbum"),
            "$root/Pictures/hiddenAlbum" to arrayOf("a.jpg")
        )
        assertEquals(
            emptyList<String>(),
            filtered(
                "$root/Pictures", "$root/Pictures/hiddenAlbum", showHidden = true,
                children = children
            )
        )
    }

    @Test
    fun files_areLeftAlone() {
        val file = RecentEntry("$root/a.txt", false, 0)
        assertEquals(
            listOf(file),
            RecentFolderFilter.filter(listOf(file), root, false) { null }
        )
    }
}
