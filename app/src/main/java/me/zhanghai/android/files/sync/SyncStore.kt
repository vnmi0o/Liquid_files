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

/**
 * Kept in the no-backup directory, so that the API key never leaves the device, and encrypted
 * there.
 */
class SyncStore(private val file: File, private val cipher: SyncCipher) {
    constructor(context: Context) : this(
        File(context.noBackupFilesDir, "sync.json"), SyncKeystoreCipher()
    )

    fun load(): SyncConfig? =
        try {
            val json = JSONObject(file.readText())
            // Saved by an earlier version, which did not encrypt it.
            val unprotected = json.optString("apiKey").ifEmpty { null }
            val apiKey = unprotected ?: cipher.decrypt(json.getString("protectedKey"))
            apiKey?.let {
                val config = SyncConfig(
                    json.getString("address"),
                    it,
                    json.optString("certificate").ifEmpty { null },
                    json.optBoolean("plain")
                )
                if (unprotected != null) {
                    protect(config)
                }
                config
            }
        } catch (e: IOException) {
            null
        } catch (e: JSONException) {
            null
        }

    private fun protect(config: SyncConfig) {
        try {
            save(config)
        } catch (e: IOException) {
            // It stays as it was, and is tried again the next time.
        }
    }

    fun save(config: SyncConfig) {
        val json = JSONObject()
            .put("address", config.address)
            .put("protectedKey", cipher.encrypt(config.apiKey))
            .put("certificate", config.certificate.orEmpty())
            .put("plain", config.plain)
        file.writeText(json.toString())
    }

    fun clear() {
        file.delete()
    }
}
