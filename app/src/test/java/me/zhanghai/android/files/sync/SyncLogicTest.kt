/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.sync

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncLogicTest {
    private val idle = SyncFolderStatus("idle", 100, 0, 0)

    private fun events(json: String) = SyncEvents.read(json)

    @Test
    fun eventsChangeStatusesWithoutAskingAgain() {
        val update = SyncEvents.apply(
            mapOf("a" to idle),
            events(
                """[{"id":1,"type":"StateChanged","data":{"folder":"a","to":"syncing"}},
                    {"id":2,"type":"FolderSummary","data":{"folder":"b",
                        "summary":{"state":"idle","globalBytes":5,"errors":2}}}]"""
            )
        )
        assertEquals("syncing", update.statuses.getValue("a").state)
        assertEquals(2, update.statuses.getValue("b").failedItems)
        assertTrue(update.stale.isEmpty())
        assertFalse(update.config || update.connections || update.pending)
    }

    @Test
    fun eventsSayWhatToReadAgain() {
        val update = SyncEvents.apply(
            emptyMap(),
            events(
                """[{"id":1,"type":"FolderResumed","data":{"id":"a"}},
                    {"id":2,"type":"DeviceConnected","data":{}},
                    {"id":3,"type":"PendingFoldersChanged","data":{}},
                    {"id":4,"type":"StateChanged","data":{"folder":"b","to":"idle"}}]"""
            )
        )
        assertEquals(setOf("a", "b"), update.stale)
        assertTrue(update.config && update.connections && update.pending)
    }

    @Test
    fun droppedEventsAreNoticed() {
        val events = events("""[{"id":5,"type":"ConfigSaved"}]""")
        assertFalse(SyncEvents.hasGap(4, events))
        assertTrue(SyncEvents.hasGap(3, events))
        assertFalse(SyncEvents.hasGap(3, emptyList()))
    }

    @Test
    fun deviceIdsAreFoundInText() {
        val id = List(8) { "ABCD234" }.joinToString("-")
        assertEquals(id, SyncDeviceIds.find("My ID: ${id.lowercase()}\n"))
        assertEquals(id, SyncDeviceIds.find(id.replace("-", "")))
        assertEquals(id, SyncDeviceIds.find(id.replace("-", " ")))
        assertNull(SyncDeviceIds.find("abcdefgh23456789"))
        assertNull(SyncDeviceIds.find("$id-ABCD234"))
    }

    @Test
    fun offeredNamesCannotLeaveTheirDirectory() {
        assertEquals("etc passwd", SyncPaths.folderName("../etc/passwd", "x"))
        assertEquals("a b", SyncPaths.folderName("a:*b.", "x"))
        assertEquals("x", SyncPaths.folderName("..", "x"))
        assertEquals("Folder", SyncPaths.folderName("/", ".."))
    }

    @Test
    fun syncedDirectoriesOverlap() {
        assertTrue(SyncPaths.overlaps("/s/Photos", "/s/photos/"))
        assertTrue(SyncPaths.overlaps("/s/Photos/2026", "/s/Photos"))
        assertTrue(SyncPaths.overlaps("/s", "/s/Photos"))
        assertFalse(SyncPaths.overlaps("/s/Photos 2", "/s/Photos"))
        assertFalse(SyncPaths.overlaps("/s/Photos", ""))
    }

    @Test
    fun theFirstFreeNameIsSuggested() {
        val taken = setOf("/s/A", "/s/A 2")
        assertEquals("/s/A 3", SyncPaths.suggest("/s", "A") { it !in taken })
        assertNull(SyncPaths.suggest("/s", "A") { false })
    }

    @Test
    fun ignoredListsKeepWhatTheyHad() {
        val device = """{"ignoredFolders":[{"time":"t0","id":"a","label":"A"}]}"""
        val added = SyncIgnoreLists.addFolder(device, "b", "B", "t1")!!
        assertEquals(2, added.length())
        assertEquals("A", added.getJSONObject(0).getString("label"))
        assertNull(SyncIgnoreLists.addFolder(device, "a", "A", "t1"))
        assertEquals(0, SyncIgnoreLists.removeFolder(device, "a").length())

        val config = JSONObject("""{"remoteIgnoredDevices":null,"folders":[]}""")
        assertTrue(SyncIgnoreLists.addDevice(config, "PC", "Laptop", "t1"))
        assertFalse(SyncIgnoreLists.addDevice(config, "PC", "Laptop", "t2"))
        assertEquals("PC", SyncIgnoreLists.devices(config.toString())[0].getString("deviceID"))
        assertTrue(SyncIgnoreLists.removeDevice(config, "PC"))
        assertFalse(SyncIgnoreLists.removeDevice(config, "PC"))
    }
}
