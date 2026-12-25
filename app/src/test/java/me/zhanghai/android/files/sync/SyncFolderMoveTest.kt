/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.sync

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SyncFolderMoveTest {
    /** Refuses what must never be asked for, and fails where a test says so. */
    private class FakeSyncthing(folder: String = FOLDER) {
        var folder: JSONObject? = JSONObject(folder)
        var ignores = """{"ignore":["*.tmp"],"error":null}"""
        val log = mutableListOf<String>()
        val sentIgnores = mutableListOf<String>()

        /** Called before a change is made; true loses the answer after it was made. */
        var onChange: (String) -> Boolean = { false }

        fun request(method: String, resource: String, body: String?): String {
            if (method == "GET") {
                return when {
                    resource == "config/folders" -> JSONArray(listOfNotNull(folder)).toString()
                    resource.startsWith("db/ignores") -> ignores
                    else -> folder.toString()
                }
            }
            val sent = body?.let { JSONObject(it) }
            val entry = "$method ${resource.substringBefore('?')}" + when {
                sent == null || sent.has("ignore") -> ""
                sent.has("path") -> " ${sent.getString("path")} ${sent.getBoolean("paused")}"
                else -> " ${sent.getBoolean("paused")}"
            }
            log += entry
            val isAnswerLost = onChange(entry)
            when {
                method == "DELETE" -> folder = null
                resource == "config/folders" -> {
                    assertNull("A folder must not be replaced", folder)
                    folder = sent
                }
                method == "PATCH" -> {
                    assertEquals(setOf("paused"), sent!!.keys().asSequence().toSet())
                    folder!!.put("paused", sent.getBoolean("paused"))
                }
                else -> sentIgnores += sent!!.getJSONArray("ignore").toString()
            }
            if (isAnswerLost) {
                unreachable()
            }
            return if (resource.startsWith("db/ignores")) ignores else ""
        }

        fun move(path: String = "/new", overlapping: SyncFolder? = null) =
            SyncFolderMover(::request, {}).move("a b", path) { overlapping }

        fun moveFails(reason: SyncMoveException.Reason, overlapping: SyncFolder? = null) {
            try {
                move(overlapping = overlapping)
            } catch (e: SyncMoveException) {
                assertEquals(reason, e.reason)
                return
            }
            fail("Did not fail")
        }
    }

    private fun assertSame(expected: String, actual: JSONObject?) {
        assertEquals(canonical(JSONObject(expected)), canonical(actual))
    }

    private fun canonical(value: Any?): Any? =
        when (value) {
            is JSONObject ->
                value.keys().asSequence().toList().associateWith { canonical(value.get(it)) }
            is JSONArray -> (0 until value.length()).map { canonical(value.get(it)) }
            else -> value
        }

    @Test
    fun removesThenAddsPausedThenResumes() {
        val server = FakeSyncthing()
        server.move()
        assertEquals(
            listOf(
                "DELETE config/folders/a%20b", "POST config/folders /new true",
                "POST db/ignores", "PATCH config/folders/a%20b false"
            ),
            server.log
        )
        assertEquals(listOf("""["*.tmp"]"""), server.sentIgnores)
        assertSame(FOLDER.replace("/old", "/new"), server.folder)
    }

    @Test
    fun pausedFolderStaysPaused() {
        val server = FakeSyncthing(FOLDER.replace("false", "true"))
        server.move()
        assertTrue(server.folder!!.getBoolean("paused"))
        assertTrue(server.log.none { it.startsWith("PATCH") })
    }

    @Test
    fun emptyIgnoresAreNotSent() {
        for (ignores in listOf("""{"ignore":null,"error":null}""", """{"ignore":[]}""")) {
            val server = FakeSyncthing()
            server.ignores = ignores
            server.move()
            assertTrue(server.sentIgnores.isEmpty())
            assertEquals("/new", server.folder!!.getString("path"))
        }
    }

    @Test
    fun refusalsChangeNothing() {
        val encrypted = FakeSyncthing()
        encrypted.folder!!.put("type", SyncSettings.TYPE_ENCRYPTED)
        encrypted.moveFails(SyncMoveException.Reason.ENCRYPTED)
        val badIgnores = FakeSyncthing()
        badIgnores.ignores = """{"ignore":["#include x"],"error":"not found"}"""
        badIgnores.moveFails(SyncMoveException.Reason.BAD_IGNORES)
        val overlapping = FakeSyncthing()
        overlapping.moveFails(
            SyncMoveException.Reason.OVERLAPS, SyncFolder("b", "", "/new", false, emptyList())
        )
        for (server in listOf(encrypted, badIgnores, overlapping)) {
            assertTrue(server.log.isEmpty())
        }
    }

    @Test
    fun failuresPutTheFolderBack() {
        for (step in listOf("DELETE", "POST config/folders /new", "POST db/ignores")) {
            for (isAnswerLost in listOf(true, false)) {
                val server = FakeSyncthing()
                var failed = false
                server.onChange = { entry ->
                    if (!failed && entry.startsWith(step)) {
                        failed = true
                        if (!isAnswerLost) {
                            unreachable()
                        }
                        true
                    } else {
                        false
                    }
                }
                server.moveFails(SyncMoveException.Reason.RESTORED)
                assertSame(FOLDER, server.folder)
            }
        }
    }

    @Test
    fun waitsForSyncthingToComeBack() {
        val server = FakeSyncthing()
        var failures = 0
        server.onChange = { entry ->
            if (entry.startsWith("POST") && ++failures < 5) {
                unreachable()
            }
            false
        }
        server.moveFails(SyncMoveException.Reason.RESTORED)
        assertSame(FOLDER, server.folder)
    }

    @Test
    fun saysWhenItCannotBePutBack() {
        val server = FakeSyncthing()
        server.onChange = { if (it.startsWith("POST")) unreachable() else false }
        server.moveFails(SyncMoveException.Reason.LOST)
    }

    @Test
    fun aMovedFolderIsNotTakenBackForStayingPaused() {
        val server = FakeSyncthing()
        server.onChange = { if (it.startsWith("PATCH")) unreachable() else false }
        server.moveFails(SyncMoveException.Reason.STILL_PAUSED)
        assertEquals("/new", server.folder!!.getString("path"))
        assertTrue(server.folder!!.getBoolean("paused"))
    }

    @get:Rule
    val directory = TemporaryFolder()

    private fun journal() =
        SyncMoveJournal(directory.root.resolve("move.json"), ReversingCipher())

    private fun FakeSyncthing.moveWithJournal(stayPaused: Boolean? = null) =
        SyncFolderMover(::request, {}, journal(), "SERVER")
            .move("a b", "/new", stayPaused) { null }

    private fun FakeSyncthing.finish() =
        SyncFolderMover(::request, {}, journal(), "SERVER").finishPending()

    private fun entry(serverId: String = "SERVER") =
        SyncMoveJournal.Entry(serverId, "/new", FOLDER, listOf("*.tmp"))

    @Test
    fun theFolderIsOnDiskBeforeItIsRemoved() {
        val server = FakeSyncthing(FOLDER.replace("false", "true"))
        var onDisk: SyncMoveJournal.Entry? = null
        server.onChange = { entry ->
            if (entry.startsWith("DELETE")) {
                onDisk = journal().read()
            }
            false
        }
        // It was only paused for the move, so it is to come back running.
        server.moveWithJournal(false)
        assertEquals("SERVER", onDisk!!.serverId)
        assertEquals("/new", onDisk!!.path)
        assertEquals("/old", JSONObject(onDisk!!.folder).getString("path"))
        assertEquals(false, JSONObject(onDisk!!.folder).getBoolean("paused"))
        assertEquals(listOf("*.tmp"), onDisk!!.ignores)
        assertNull(journal().read())
    }

    @Test
    fun nothingIsKeptOncePutBack() {
        val server = FakeSyncthing()
        var failed = false
        server.onChange = { entry ->
            if (!failed && entry.startsWith("POST")) {
                failed = true
                unreachable()
            }
            false
        }
        assertMoveFails(SyncMoveException.Reason.RESTORED) { server.moveWithJournal() }
        assertNull(journal().read())
    }

    @Test
    fun theFolderStaysOnDiskIfItCannotBePutBack() {
        val server = FakeSyncthing()
        server.onChange = { if (it.startsWith("POST")) unreachable() else false }
        assertMoveFails(SyncMoveException.Reason.LOST) { server.moveWithJournal() }
        assertEquals("/old", JSONObject(journal().read()!!.folder).getString("path"))
    }

    @Test
    fun aFolderLeftRemovedIsAddedBack() {
        val server = FakeSyncthing()
        server.folder = null
        journal().write(entry())
        server.finish()
        assertSame(FOLDER, server.folder)
        assertNull(journal().read())
    }

    @Test
    fun aFolderAlreadyMovedGetsItsPatternsAndRuns() {
        val moved = FOLDER.replace("/old", "/new").replace("false", "true")
        val server = FakeSyncthing(moved)
        journal().write(entry())
        server.finish()
        assertEquals(listOf("""["*.tmp"]"""), server.sentIgnores)
        assertSame(FOLDER.replace("/old", "/new"), server.folder)
        assertNull(journal().read())
    }

    @Test
    fun aFolderThatWasNotTouchedIsLeftAlone() {
        val server = FakeSyncthing()
        journal().write(entry())
        server.finish()
        assertTrue(server.log.isEmpty())
        assertNull(journal().read())
    }

    @Test
    fun anotherSyncthingsFolderIsNotAddedHere() {
        val server = FakeSyncthing()
        server.folder = null
        journal().write(entry("OTHER"))
        server.finish()
        assertTrue(server.log.isEmpty())
        assertEquals("OTHER", journal().read()!!.serverId)
    }

    private fun assertMoveFails(reason: SyncMoveException.Reason, move: () -> Unit) {
        try {
            move()
        } catch (e: SyncMoveException) {
            assertEquals(reason, e.reason)
            return
        }
        fail("Did not fail")
    }

    @Test
    fun overlappingPlaces() {
        val folders = listOf(
            SyncFolder("a", "", "~/Sync", false, emptyList()),
            SyncFolder("b", "", "/sdcard/Music", false, emptyList())
        )
        fun find(path: String) = SyncPlaces.overlapping(folders, path, "/home/") {
            it.replace("/sdcard", "/storage/emulated/0")
        }?.id
        assertEquals("a", find("/home/Sync"))
        assertEquals("a", find("/home/Sync/Photos"))
        assertEquals("a", find("/home"))
        assertEquals("b", find("/storage/emulated/0/music/"))
        assertEquals("b", find("/storage/emulated/0"))
        assertNull(find("/home/Sync 2"))
        assertNull(find("/storage/emulated/0/Movies"))
    }

    private companion object {
        const val FOLDER = """{"id":"a b","label":"L","path":"/old","type":"sendonly",
            "paused":false,"minDiskFree":{"value":2.5,"unit":"GB"},"unknownField":[1,null],
            "devices":[{"deviceID":"D","introducedBy":"","encryptionPassword":"secret"}],
            "versioning":{"type":"staggered","params":{"maxAge":"86400"}}}"""

        fun unreachable(): Nothing = throw SyncException(SyncException.Kind.UNREACHABLE)
    }
}
