/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.sync

import android.content.Context
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException

/** Kept in the no-backup directory, so that the API key never leaves the device. */
class SyncStore(context: Context) {
    private val file = File(context.noBackupFilesDir, "sync.json")

    fun load(): SyncConfig? =
        try {
            val json = JSONObject(file.readText())
            SyncConfig(
                json.getString("address"),
                json.getString("apiKey"),
                json.optString("certificate").ifEmpty { null },
                json.optBoolean("plain")
            )
        } catch (e: IOException) {
            null
        } catch (e: JSONException) {
            null
        }

    fun save(config: SyncConfig) {
        val json = JSONObject()
            .put("address", config.address)
            .put("apiKey", config.apiKey)
            .put("certificate", config.certificate.orEmpty())
            .put("plain", config.plain)
        file.writeText(json.toString())
    }

    fun clear() {
        file.delete()
    }
}
