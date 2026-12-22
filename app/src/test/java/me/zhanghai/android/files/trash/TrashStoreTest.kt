/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.trash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

class TrashStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var volume: File
    private lateinit var store: TrashStore

    private val trashDirectory: File
        get() = File(volume, TrashPaths.DIRECTORY)

    @Before
    fun setUp() {
        volume = folder.root.canonicalFile
        store = TrashStore(volume, ::replacingRename)
    }

    // Replaces an existing file like rename(2) on Android does, on every system tests run on.
    private fun replacingRename(source: File, target: File): Boolean =
        try {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            true
        } catch (e: IOException) {
            false
        }

    private fun create(path: String, text: String = path): File =
        File(volume, path).apply {
            parentFile!!.mkdirs()
            writeText(text)
        }

    private fun trashFails(store: TrashStore, file: File) {
        try {
            store.trash(file, 1)
        } catch (e: IOException) {
            return
        }
        fail("Should not be moved to Trash: $file")
    }

    @Test
    fun trashAndRestore_bringsBackFileAndFolders() {
        val file = create("DCIM/Camera/a.jpg")
        store.trash(file, 5)
        assertFalse(file.exists())
        val entry = store.list().single()
        assertEquals("a.jpg", entry.name)
        assertEquals("DCIM/Camera/a.jpg", entry.originalPath)
        assertEquals(5L, entry.deletedMillis)

        assertTrue(File(volume, "DCIM/Camera").delete())
        assertEquals(file, store.restore(entry))
        assertEquals("DCIM/Camera/a.jpg", file.readText())
        assertTrue(store.list().isEmpty())
        assertFalse(trashDirectory.exists())
    }

    @Test
    fun folder_movesWithItsContents() {
        create("a/b/c.txt")
        store.trash(File(volume, "a"), 1)
        val entry = store.list().single()
        assertTrue(entry.isDirectory)
        store.restore(entry)
        assertEquals("a/b/c.txt", File(volume, "a/b/c.txt").readText())
    }

    @Test
    fun sameNameTrashedTwice_keepsBoth() {
        store.trash(create("a.txt", "first"), 1)
        store.trash(create("a.txt", "second"), 1)
        val entries = store.list()
        assertEquals(2, entries.size)
        entries.forEach { store.restore(it) }
        assertEquals(
            setOf("first", "second"),
            setOf(File(volume, "a.txt").readText(), File(volume, "a (1).txt").readText())
        )
    }

    @Test
    fun restore_neverOverwrites() {
        store.trash(create("a.txt", "old"), 1)
        create("a.txt", "new")
        create("a (1).txt", "other")
        assertEquals(File(volume, "a (2).txt"), store.restore(store.list().single()))
        assertEquals("new", File(volume, "a.txt").readText())
        assertEquals("other", File(volume, "a (1).txt").readText())
        assertEquals("old", File(volume, "a (2).txt").readText())
    }

    @Test
    fun restoreFolder_neverMergesOrReplaces() {
        create("a/old.txt")
        store.trash(File(volume, "a"), 1)
        create("a/new.txt")
        assertEquals(File(volume, "a (1)"), store.restore(store.list().single()))
        assertEquals(listOf("new.txt"), File(volume, "a").list()!!.toList())
        assertEquals(listOf("old.txt"), File(volume, "a (1)").list()!!.toList())
    }

    @Test
    fun failedMove_leavesTheFileAndNoTrace() {
        val file = create("a.txt")
        val failing = TrashStore(volume) { _, _ -> false }
        trashFails(failing, file)
        assertEquals("a.txt", file.readText())
        assertTrue(store.list().isEmpty())
    }

    @Test
    fun failedRestore_leavesTheItemInTrash() {
        store.trash(create("a.txt"), 1)
        val entry = store.list().single()
        try {
            TrashStore(volume) { _, _ -> false }.restore(entry)
            fail()
        } catch (expected: IOException) {
        }
        assertEquals(entry, store.list().single())
        assertFalse(File(volume, "a.txt").exists())
    }

    @Test
    fun trashItself_isRefused() {
        store.trash(create("a.txt"), 1)
        trashFails(store, trashDirectory)
        trashFails(store, File(trashDirectory, store.list().single().id))
        trashFails(store, volume)
        trashFails(store, volume.parentFile!!)
        assertEquals(1, store.list().size)
    }

    @Test
    fun diedBeforeTheMove_isCleanedUpWithoutLosingAnything() {
        val file = create("a.txt")
        create("${TrashPaths.DIRECTORY}/5-ab/info", TrashInfoCodec.encode(TrashInfo("a.txt", 5)))
        assertTrue(File(trashDirectory, "5-ab/files").mkdir())
        assertTrue(store.list().isEmpty())
        assertFalse(File(trashDirectory, "5-ab").exists())
        assertTrue(file.exists())
    }

    @Test
    fun lostInfo_stillListsAndRestoresTheItem() {
        store.trash(create("folder/a.txt"), 7)
        File(trashDirectory, "${store.list().single().id}/info").writeText("broken")
        val entry = store.list().single()
        assertNull(entry.originalPath)
        assertEquals(7L, entry.deletedMillis)
        assertEquals(
            File(volume, "${TrashStore.RESTORED_DIRECTORY}/a.txt"), store.restore(entry)
        )
    }

    @Test
    fun originalFolderIsNowAFile_restoresElsewhere() {
        store.trash(create("folder/a.txt"), 1)
        assertTrue(File(volume, "folder").delete())
        create("folder", "a file")
        val restored = store.restore(store.list().single())
        assertEquals(File(volume, "${TrashStore.RESTORED_DIRECTORY}/a.txt"), restored)
        assertEquals("a file", File(volume, "folder").readText())
    }

    @Test
    fun delete_removesOnlyThatEntry() {
        create("a/b/c.txt")
        store.trash(File(volume, "a"), 1)
        store.trash(create("keep.txt"), 2)
        val (keep, delete) = store.list()
        assertTrue(store.delete(delete))
        assertEquals(listOf(keep), store.list())
        assertEquals("keep.txt", store.restore(keep).readText())
    }

    @Test
    fun unknownFilesInTheTrashFolder_areLeftAlone() {
        store.trash(create("a.txt"), 1)
        val foreign = create("${TrashPaths.DIRECTORY}/foreign/x.txt")
        store.delete(store.list().single())
        assertTrue(store.list().isEmpty())
        assertTrue(foreign.exists())
    }
}
