/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Stands in for the device's key, which only exists on Android. */
class ReversingCipher : SyncCipher {
    override fun encrypt(text: String): String = "locked:" + text.reversed()

    override fun decrypt(text: String): String? =
        if (text.startsWith("locked:")) text.removePrefix("locked:").reversed() else null
}

class SyncProtectedStorageTest {
    @get:Rule
    val directory = TemporaryFolder()

    private val config = SyncConfig("127.0.0.1:8384", "the-secret-key", "AB:CD", false)

    @Test
    fun theKeyIsNotReadableOnDisk() {
        val file = directory.root.resolve("sync.json")
        SyncStore(file, ReversingCipher()).save(config)
        assertFalse(file.readText().contains("the-secret-key"))
        assertEquals(config, SyncStore(file, ReversingCipher()).load())
    }

    @Test
    fun aKeySavedUnprotectedIsReadAndThenProtected() {
        val file = directory.root.resolve("sync.json")
        file.writeText(
            """{"address":"127.0.0.1:8384","apiKey":"the-secret-key",
                "certificate":"AB:CD","plain":false}"""
        )
        assertEquals(config, SyncStore(file, ReversingCipher()).load())
        assertFalse(file.readText().contains("the-secret-key"))
        assertEquals(config, SyncStore(file, ReversingCipher()).load())
    }

    @Test
    fun aKeyThatCannotBeReadIsAskedForAgain() {
        val file = directory.root.resolve("sync.json")
        file.writeText("""{"address":"127.0.0.1:8384","protectedKey":"of another device"}""")
        assertNull(SyncStore(file, ReversingCipher()).load())
    }

    @Test
    fun theFolderBeingMovedIsKeptAndNotReadableOnDisk() {
        val file = directory.root.resolve("move.json")
        val entry = SyncMoveJournal.Entry(
            "SERVER", "/new", """{"id":"a","password":"the-secret"}""", listOf("*.tmp")
        )
        SyncMoveJournal(file, ReversingCipher()).write(entry)
        assertFalse(file.readText().contains("the-secret"))
        assertEquals(entry, SyncMoveJournal(file, ReversingCipher()).read())
        SyncMoveJournal(file, ReversingCipher()).clear()
        assertNull(SyncMoveJournal(file, ReversingCipher()).read())
    }

    @Test
    fun foldersOnSharedStorageIgnorePermissions() {
        for (path in listOf("/storage/emulated/0/Sync", "/sdcard/Sync", "/storage/1A2B-3C4D/x")) {
            val folder = SyncNewFolders.create("""{"ignorePerms":false}""", "a", "A", path)
            assertTrue(path, folder.getBoolean("ignorePerms"))
        }
        val elsewhere = SyncNewFolders.create("""{"ignorePerms":false}""", "a", "A", "/home/x")
        assertFalse(elsewhere.getBoolean("ignorePerms"))
        assertEquals("/home/x", elsewhere.getString("path"))
        assertEquals("a", elsewhere.getString("id"))
        assertEquals("A", elsewhere.getString("label"))
    }
}
