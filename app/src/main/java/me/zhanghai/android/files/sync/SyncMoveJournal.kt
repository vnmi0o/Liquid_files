/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.sync

import android.content.Context
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException

/**
 * The folder being moved, kept on disk while Syncthing does not have it, so that closing the app
 * then does not lose its setup. It can hold passwords, so all of it is protected.
 */
class SyncMoveJournal(private val file: File, private val cipher: SyncCipher) {
    constructor(context: Context) : this(
        File(context.noBackupFilesDir, "sync-move"), SyncKeystoreCipher()
    )

    data class Entry(
        /** The device ID of the Syncthing that had it. */
        val serverId: String,
        /** Where it was being moved to. */
        val path: String,
        /** As it was, to be added again. */
        val folder: String,
        val ignores: List<String>
    )

    fun write(entry: Entry) {
        val json = JSONObject()
            .put("serverId", entry.serverId)
            .put("path", entry.path)
            .put("folder", entry.folder)
            .put("ignores", JSONArray(entry.ignores))
        file.writeText(cipher.encrypt(json.toString()))
    }

    fun read(): Entry? =
        try {
            cipher.decrypt(file.readText())?.let {
                val json = JSONObject(it)
                val ignores = json.getJSONArray("ignores")
                Entry(
                    json.getString("serverId"),
                    json.getString("path"),
                    json.getString("folder"),
                    (0 until ignores.length()).map(ignores::getString)
                )
            }
        } catch (e: IOException) {
            null
        } catch (e: JSONException) {
            null
        }

    fun clear() {
        file.delete()
    }
}
