/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.DataInputStream

class FileNameIndexTest {
    private val root = "/storage/emulated/0"

    private val tree = mapOf(
        root to listOf(
            folder("Zebra"), folder("Download"), folder(".cache"), folder("Android"),
            folder("Pictures")
        ),
        "$root/Zebra" to listOf(file("report-z.txt")),
        "$root/Download" to listOf(file("Report.pdf"), file(".report.tmp")),
        "$root/.cache" to listOf(file("report.bin")),
        "$root/Android" to listOf(folder("data"), folder("media")),
        "$root/Android/data" to listOf(file("report.other")),
        "$root/Android/media" to listOf(file("report.jpg")),
        "$root/Pictures" to listOf(folder("hiddenAlbum"), file("x.hnhgp")),
        "$root/Pictures/hiddenAlbum" to listOf(file("report.secret"))
    )

    private fun folder(name: String) = FileNameIndex.Child(name, true)

    private fun file(name: String) = FileNameIndex.Child(name, false)

    private fun build(maxEntries: Int = 1000) =
        FileNameIndex.build(root, 100, { tree[it] }, maxEntries = maxEntries)!!

    @Test
    fun matchesIgnoringCaseWithLikelyFoldersFirst() {
        assertEquals(
            listOf(
                "$root/Download/Report.pdf", "$root/Zebra/report-z.txt",
                "$root/Android/media/report.jpg"
            ),
            build().search(root, "REPORT", false, 100)
        )
    }

    @Test
    fun skipsDotFoldersUnlessShownOrSearchedFromInside() {
        val hidden = "$root/.cache/report.bin"
        assertTrue(hidden in build().search(root, "report", true, 100))
        assertFalse(hidden in build().search(root, "report", false, 100))
        assertEquals(listOf(hidden), build().search("$root/.cache", "report", false, 100))
    }

    @Test
    fun neverGivesTheTrash() {
        val trash = "$root/.LiquidFilesTrash"
        val tree = mapOf(
            root to listOf(folder(".LiquidFilesTrash")),
            trash to listOf(file("report.pdf"))
        )
        val built = FileNameIndex.build(root, 100, { tree[it] })!!
        assertEquals(emptyList<String>(), built.folders.flatMap { it.names })
        // As stored by an earlier version.
        val stored = FileNameIndex(
            root, 100,
            listOf(
                FileNameIndex.Folder("", listOf(".LiquidFilesTrash"), booleanArrayOf(true)),
                FileNameIndex.Folder(
                    ".LiquidFilesTrash", listOf("report.pdf"), booleanArrayOf(false)
                )
            )
        )
        assertEquals(emptyList<String>(), stored.search(root, "report", true, 100))
        assertEquals(emptyList<String>(), stored.search(root, "Trash", true, 100))
        assertEquals(emptyList<String>(), stored.search(trash, "report", true, 100))
    }

    @Test
    fun aTrailingSpaceFromTheKeyboardStillFindsTheFolder() {
        assertEquals(listOf("$root/Pictures"), build().search(root, "pictures ", false, 100))
        assertEquals(emptyList<String>(), build().search(root, " ", false, 100))
    }

    @Test
    fun foldersAreNotCrowdedOutByFiles() {
        val tree = mapOf(
            root to listOf(folder("Download"), folder("Zebra")),
            "$root/Download" to List(10) { file("camera_$it.jpg") },
            "$root/Zebra" to listOf(folder("old camera"), folder("Camera"))
        )
        val index = FileNameIndex.decode(
            FileNameIndex.build(root, 100, { tree[it] })!!.encode()
        )!!
        val folders = listOf("$root/Zebra/Camera", "$root/Zebra/old camera")
        assertEquals(
            folders + "$root/Download/camera_0.jpg", index.search(root, "camera", false, 3)
        )
        assertEquals(folders, index.search(root, "camera", false, 100, foldersOnly = true))
    }

    @Test
    fun includesDotFilesOnlyWhenHiddenFilesAreShown() {
        assertEquals(
            listOf("$root/Download/.report.tmp"), build().search(root, ".report", true, 100)
        )
        assertEquals(emptyList<String>(), build().search(root, ".report", false, 100))
    }

    @Test
    fun privateAndOtherAppFilesAreNeverStored() {
        val names = build().folders.flatMap { it.names }
        assertEquals(
            emptyList<String>(),
            names.filter { it in setOf("data", "hiddenAlbum", "x.hnhgp", "report.secret") }
        )
    }

    @Test
    fun staysBelowTheSearchedFolderAndTheLimit() {
        assertEquals(
            listOf("$root/Android/media/report.jpg"),
            build().search("$root/Android", "report", false, 100)
        )
        // Not a prefix of another folder's name.
        assertEquals(emptyList<String>(), build().search("$root/Down", "report", false, 100))
        assertEquals(1, build().search(root, "report", false, 1).size)
        assertEquals(emptyList<String>(), build().search(root, "", false, 100))
    }

    @Test
    fun stopsAtTheEntryCap() {
        assertEquals(3, build(maxEntries = 3).folders.sumOf { it.names.size })
    }

    @Test
    fun canceledBuildGivesNothing() {
        assertNull(FileNameIndex.build(root, 100, { tree[it] }, { true }))
    }

    @Test
    fun survivesEncoding() {
        val index = build()
        val bytes = index.encode()
        val decoded = FileNameIndex.decode(bytes)!!
        assertEquals(root, decoded.root)
        assertEquals(100L, decoded.builtAtMillis)
        assertEquals(
            index.search(root, "report", true, 100), decoded.search(root, "report", true, 100)
        )
        assertEquals(
            100L, FileNameIndex.decodeBuiltAt(DataInputStream(ByteArrayInputStream(bytes)))
        )
    }

    @Test
    fun rejectsDamagedBytes() {
        val bytes = build().encode()
        assertNull(FileNameIndex.decode(ByteArray(0)))
        assertNull(FileNameIndex.decode(ByteArray(100)))
        assertNull(FileNameIndex.decode(bytes.copyOf(bytes.size - 1)))
        bytes[bytes.size / 2] = (bytes[bytes.size / 2] + 1).toByte()
        assertNull(FileNameIndex.decode(bytes))
        assertNull(
            FileNameIndex.decodeBuiltAt(DataInputStream(ByteArrayInputStream(ByteArray(3))))
        )
    }

    @Test
    fun refreshesWhenMissingOldOrChanged() {
        val day = FileNameIndex.MAX_AGE_MILLIS
        val interval = FileNameIndex.MIN_REBUILD_INTERVAL_MILLIS
        val built = 10 * day
        assertEquals(0L, FileNameIndex.refreshDelayMillis(null, 0, built))
        assertNull(FileNameIndex.refreshDelayMillis(built, 0, built + 1))
        assertEquals(0L, FileNameIndex.refreshDelayMillis(built, 0, built + day))
        assertEquals(0L, FileNameIndex.refreshDelayMillis(built, 0, built - 1))
        assertEquals(
            interval - 1, FileNameIndex.refreshDelayMillis(built, built + 1, built + 1)
        )
        assertEquals(0L, FileNameIndex.refreshDelayMillis(built, built + 1, built + interval))
    }
}
