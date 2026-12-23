/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SyncTest {
    @Test
    fun addressesOfThisDeviceOnly() {
        assertEquals(SyncAddresses.DEFAULT, SyncAddresses.normalize("  "))
        assertEquals("127.0.0.1:8385", SyncAddresses.normalize("8385"))
        assertEquals("localhost:8384", SyncAddresses.normalize("https://localhost:8384/"))
        assertEquals("[::1]:8384", SyncAddresses.normalize("[::1]:8384"))
        assertNull(SyncAddresses.normalize("192.168.1.5:8384"))
        assertNull(SyncAddresses.normalize("127.0.0.1.evil.example:8384"))
        assertNull(SyncAddresses.normalize("127.0.0.1:8384@evil.example:80"))
        assertNull(SyncAddresses.normalize("127.0.0.1:99999"))
    }

    @Test
    fun folderStates() {
        val folder = SyncFolder("a", "", "/p", false, emptyList())
        fun state(state: String, need: Long = 0, failed: Int = 0) =
            SyncParser.folderState(folder, SyncFolderStatus(state, 100, need, failed))

        assertEquals(SyncFolderState.UP_TO_DATE, state("idle"))
        assertEquals(SyncFolderState.OUT_OF_SYNC, state("idle", need = 1))
        assertEquals(SyncFolderState.FAILED, state("idle", failed = 2))
        assertEquals(SyncFolderState.SYNCING, state("sync-preparing", need = 5))
        assertEquals(SyncFolderState.SCANNING, state("scan-waiting"))
        assertEquals(SyncFolderState.FAILED, state("error"))
        assertEquals(
            SyncFolderState.PAUSED, SyncParser.folderState(folder.copy(paused = true), null)
        )
    }

    @Test
    fun percentIsNotFullWhileSomethingIsMissing() {
        assertEquals(99, SyncParser.percent(SyncFolderStatus("syncing", 1_000_000, 1, 0)))
        assertEquals(25, SyncParser.percent(SyncFolderStatus("syncing", 100, 75, 0)))
        assertEquals(100, SyncParser.percent(SyncFolderStatus("idle", 0, 0, 0)))
    }

    @Test
    fun thisDeviceIsNotAPeer() {
        val devices = SyncParser.devices(
            """[{"deviceID":"ME"},{"deviceID":"PC","name":"Laptop","paused":false}]""",
            """{"connections":{"PC":{"connected":true}}}""",
            "ME"
        )
        assertEquals(listOf(SyncDevice("PC", "Laptop", false, true)), devices)
    }

    @Test
    fun offeredFolders() {
        val offers = SyncParser.pendingFolders(
            """{"abc":{"offeredBy":{"PC":{"label":"Notes","receiveEncrypted":false}}}}"""
        )
        assertEquals(listOf(SyncPendingFolder("abc", "Notes", "PC", false)), offers)
    }

    @Test
    fun sharingKeepsTheEntriesThatStay() {
        val devices = SyncParser.sharedDevices(
            """{"devices":[{"deviceID":"PC","encryptionPassword":"x"},{"deviceID":"OLD"}]}""",
            listOf("PC", "NEW")
        )
        assertEquals(2, devices.length())
        assertEquals("x", devices.getJSONObject(0).getString("encryptionPassword"))
        assertEquals("NEW", devices.getJSONObject(1).getString("deviceID"))
        // Named, so that the old entry at that place does not lend its values.
        assertEquals("", devices.getJSONObject(1).getString("encryptionPassword"))
    }

    @Test
    fun missingItemsWithoutBytesAreNotUpToDate() {
        val folder = SyncFolder("a", "", "/p", false, emptyList())
        val status = SyncFolderStatus("idle", 100, 0, 0, needItems = 3)
        assertEquals(SyncFolderState.OUT_OF_SYNC, SyncParser.folderState(folder, status))
        assertEquals(99, SyncParser.percent(status))
    }

    @Test
    fun keysThatCannotBeSentAreRefused() {
        assertEquals(true, SyncKeys.isValid("abcDEF-123_"))
        assertEquals(false, SyncKeys.isValid("abc\ndef"))
        assertEquals(false, SyncKeys.isValid("abc def"))
        assertEquals(false, SyncKeys.isValid(""))
    }
}
