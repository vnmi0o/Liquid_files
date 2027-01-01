package me.zhanghai.android.files.adaptive

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RecentActivityTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun aSyncedFileCountsFromWhenItArrived() {
        assertEquals(900L, RecentActivity.timeOf(900, 100, 1000))
    }

    @Test
    fun anEditedFileCountsFromTheEdit() {
        assertEquals(800L, RecentActivity.timeOf(100, 800, 1000))
    }

    @Test
    fun aChangedTimeStillToComeSaysNothing() {
        assertEquals(100L, RecentActivity.timeOf(100, 5000, 1000))
    }

    @Test
    fun aPathKnownTwiceKeepsItsLatestTimeAndItsMaker() {
        val entries = listOf(
            RecentEntry("/a", false, 100, "app"),
            RecentEntry("/b", false, 300),
            RecentEntry("/a", false, 500)
        )
        assertEquals(
            listOf(RecentEntry("/a", false, 500, "app"), RecentEntry("/b", false, 300)),
            RecentActivity.newest(entries, 10)
        )
    }

    @Test
    fun onlyTheNewestAreKept() {
        val entries = listOf(
            RecentEntry("/old", false, 1), RecentEntry("/new", false, 3),
            RecentEntry("/mid", false, 2)
        )
        assertEquals(listOf("/new", "/mid"), RecentActivity.newest(entries, 2).map { it.path })
    }

    @Test
    fun documentsOfHiddenFoldersAreFoundWithoutTheirDotFiles() {
        val root = folder.root
        val documents = File(root, RecentActivity.documentFolders.first().path).apply { mkdirs() }
        File(documents, "shown.pdf").writeText("a")
        File(documents, "Private").mkdir()
        File(documents, "Private/.nomedia").writeText("")
        File(documents, "Private/received.pdf").writeText("b")
        val found = RecentActivity.documents(root)
        assertEquals(
            setOf("shown.pdf", "received.pdf"), found.map { File(it.path).name }.toSet()
        )
        assertEquals(setOf("com.whatsapp"), found.map { it.sourcePackage }.toSet())
    }

    @Test
    fun touchedFilesSurviveBeingStored() {
        val touched = listOf(TouchedFile("/a/one file.pdf", 5), TouchedFile("/b", 3))
        assertEquals(touched, TouchedFiles.decode(TouchedFiles.encode(touched)))
        assertEquals(emptyList<TouchedFile>(), TouchedFiles.decode(null))
    }
}
