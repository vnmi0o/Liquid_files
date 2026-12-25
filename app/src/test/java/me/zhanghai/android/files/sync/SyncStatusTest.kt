/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.sync

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class SyncStatusTest {
    private fun event(type: String, data: String) = SyncEvent(1, type, JSONObject(data))

    @Test
    fun ratesAreNeverNegative() {
        val before = SyncCounters(1000, 2000, 1000)
        assertEquals(500L to 0L, SyncCounters(2000, 0, 3000).rates(before))
        assertEquals(0L to 0L, before.rates(null))
    }

    @Test
    fun completionIsNotFullWhileSomethingIsMissing() {
        val completion = SyncStatusParser.completion(
            """{"completion":100,"needBytes":0,"needItems":0,"needDeletes":2}"""
        )
        assertEquals(99, completion.percent)
        assertEquals(2L, completion.needItems)
    }

    @Test
    fun neverSeenDevicesAreLeftOut() {
        val seen = SyncStatusParser.lastSeen(
            """{"A":{"lastSeen":"1970-01-01T02:00:00+02:00"},
                "B":{"lastSeen":"2026-12-20T10:00:00Z"}}"""
        )
        assertEquals(mapOf("B" to "2026-12-20T10:00:00Z"), seen)
    }

    @Test
    fun neededFilesComeInTheOrderTheyAreFetched() {
        val files = SyncStatusParser.needed(
            """{"rest":[{"name":"c","size":3}],"progress":[{"name":"a","size":1}],
                "queued":[{"name":"b","size":2}]}"""
        )
        assertEquals(listOf("a", "b", "c"), files.map { it.name })
    }

    @Test
    fun downloadsAreFinishedByItemFinished() {
        val tracker = SyncTransferTracker { _, _, _ -> null }
        tracker.apply(
            listOf(event("DownloadProgress", """{"f":{"a":{"bytesTotal":100,"bytesDone":40}}}"""))
        )
        assertEquals(0.4f, tracker.current.single().fraction, 0.001f)
        val finished = tracker.apply(
            listOf(event("ItemFinished", """{"folder":"f","item":"a","error":null}"""))
        )
        assertEquals("a", finished.single().name)
        assertTrue(tracker.current.isEmpty())
    }

    private val uploadSize = 10L * 128 * 1024

    private fun uploads() = SyncTransferTracker { _, _, _ -> uploadSize }

    private fun SyncTransferTracker.report(state: String) = apply(
        listOf(event("RemoteDownloadProgress", """{"device":"D","folder":"f","state":$state}"""))
    )

    @Test
    fun uploadThatLeftTheReportWaitsForTheNeedList() {
        val tracker = uploads()
        tracker.report("""{"a":9}""")
        assertTrue(tracker.report("{}").isEmpty())
        assertEquals(setOf("D" to "f"), tracker.leaving)
        assertEquals(listOf("a"), tracker.current.map { it.name })
    }

    @Test
    fun uploadIsFinishedWhenNoLongerNeededHoweverLittleWasReported() {
        val tracker = uploads()
        tracker.report("""{"a":1}""")
        tracker.report("{}")
        val finished = tracker.confirm("D", "f", emptySet(), true, 0)
        assertEquals(listOf("a"), finished.map { it.name })
        assertEquals(1f, finished.single().fraction, 0.001f)
        assertEquals(uploadSize, finished.single().size)
        assertTrue(tracker.current.isEmpty())
        assertTrue(tracker.leaving.isEmpty())
    }

    @Test
    fun uploadThatStaysNeededIsDroppedWithoutFinishing() {
        val tracker = uploads()
        tracker.report("""{"a":9}""")
        tracker.report("{}")
        assertTrue(tracker.confirm("D", "f", setOf("a"), true, 1000).isEmpty())
        assertEquals(listOf("a"), tracker.current.map { it.name })
        assertTrue(tracker.confirm("D", "f", setOf("a"), true, 16_000).isEmpty())
        assertTrue(tracker.current.isEmpty())
        assertTrue(tracker.leaving.isEmpty())
    }

    @Test
    fun uploadThatComesBackIsNoLongerLeaving() {
        val tracker = uploads()
        tracker.report("""{"a":3}""")
        tracker.report("{}")
        tracker.report("""{"a":5}""")
        assertTrue(tracker.leaving.isEmpty())
        assertTrue(tracker.confirm("D", "f", emptySet(), true, 0).isEmpty())
        assertEquals(listOf("a"), tracker.current.map { it.name })
    }

    @Test
    fun cutOffNeedListOnlyVouchesForNearlyWholeUploads() {
        val tracker = uploads()
        tracker.report("""{"a":9,"b":1}""")
        tracker.report("{}")
        val finished = tracker.confirm("D", "f", emptySet(), false, 0)
        assertEquals(listOf("a"), finished.map { it.name })
        assertTrue(tracker.current.isEmpty())
    }

    @Test
    fun blocksGrowWithTheFile() {
        assertEquals(128L * 1024, SyncTransferTracker.blockSize(1000))
        assertEquals(1024L * 1024, SyncTransferTracker.blockSize(1000L * 1024 * 1024))
        assertEquals(16L * 1024 * 1024, SyncTransferTracker.blockSize(1L shl 40))
    }

    @Test
    fun storageRootsAreRefused() {
        for (root in listOf(
            "/", "/storage/emulated/0", "/storage/emulated/0/", "/storage/1A2B-3C4D", "/sdcard",
            "/storage"
        )) {
            assertTrue(root, SyncPaths.isRoot(root, "/data/home"))
        }
        assertTrue(SyncPaths.isRoot("/data/home/", "/data/home"))
        assertFalse(SyncPaths.isRoot("/storage/emulated/0/Sync", "/data/home"))
    }

    @Test
    fun copyingNeverWritesOverADifferentFile() {
        val root = Files.createTempDirectory("sync").toFile()
        try {
            val from = File(root, "from").apply { mkdirs() }
            val to = File(root, "to").apply { mkdirs() }
            File(from, "a/b").mkdirs()
            File(from, "a/b/new").writeText("new")
            File(from, "same").writeText("same")
            File(to, "same").writeText("same")
            File(from, "other").writeText("mine")
            File(to, "other").writeText("theirs")
            val reason = try {
                SyncPlaces.copyFiles(from, to)
                null
            } catch (e: SyncMoveException) {
                e.reason
            }
            assertEquals(SyncMoveException.Reason.CONFLICT, reason)
            // Nothing was copied before the difference was found.
            assertFalse(File(to, "a").exists())
            File(to, "other").writeText("mine")
            SyncPlaces.copyFiles(from, to)
            assertEquals("new", File(to, "a/b/new").readText())
            assertEquals("new", File(from, "a/b/new").readText())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun secretsAreNotRead() {
        val gui = SyncSettings.withoutSecrets(
            JSONObject("""{"apiKey":"k","password":"p","user":"u"}""")
        )
        assertEquals(listOf("user"), gui.keys().asSequence().toList())
    }

    @Test
    fun networksAndJsonAreChecked() {
        assertTrue(SyncInput.NETWORKS.accepts("192.168.0.0/16\n!fd00::/8"))
        assertFalse(SyncInput.NETWORKS.accepts("192.168.0.1"))
        assertTrue(SyncInput.JSON.accepts("""{"a":1}"""))
        assertFalse(SyncInput.JSON.accepts("{a"))
    }
}
