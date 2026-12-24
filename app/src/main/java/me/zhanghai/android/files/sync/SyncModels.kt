/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.sync

import org.json.JSONArray
import org.json.JSONObject

data class SyncFolder(
    val id: String,
    val label: String,
    val path: String,
    val paused: Boolean,
    val deviceIds: List<String>,
    val type: String = "",
    /** The devices that have an encryption password here; the passwords are not kept. */
    val encryptedFor: Set<String> = emptySet()
) {
    val name: String
        get() = label.ifEmpty { id }
}

data class SyncFolderStatus(
    val state: String,
    val globalBytes: Long,
    val needBytes: Long,
    val failedItems: Int,
    /** Also counts deletions, folders and empty files, which need no bytes. */
    val needItems: Long = 0,
    /** Why the folder as a whole does not work. */
    val error: String = "",
    /** Changed here in a folder that only receives. */
    val localChanges: Long = 0
)

data class SyncDevice(
    val id: String,
    val name: String,
    val paused: Boolean,
    val connected: Boolean,
    val untrusted: Boolean = false
) {
    val displayName: String
        get() = name.ifEmpty { SyncParser.shortId(id) }
}

data class SyncPendingDevice(val id: String, val name: String)

data class SyncPendingFolder(
    val id: String,
    val label: String,
    val deviceId: String,
    val receiveEncrypted: Boolean,
    /** The offering device keeps it encrypted, so sharing with it takes the password. */
    val remoteEncrypted: Boolean = false
)

data class SyncItemError(val path: String, val error: String)

/** Something that was ignored; without a [folderId] it is the device itself. */
data class SyncIgnoredRequest(val deviceId: String, val folderId: String?, val name: String)

data class SyncOverview(
    val myId: String,
    val folders: List<SyncFolder>,
    val statuses: Map<String, SyncFolderStatus>,
    val devices: List<SyncDevice>,
    val pendingDevices: List<SyncPendingDevice>,
    val pendingFolders: List<SyncPendingFolder>
)

enum class SyncFolderState { PAUSED, UP_TO_DATE, OUT_OF_SYNC, SCANNING, SYNCING, FAILED, UNKNOWN }

object SyncParser {
    fun folderState(folder: SyncFolder, status: SyncFolderStatus?): SyncFolderState =
        when {
            folder.paused -> SyncFolderState.PAUSED
            status == null -> SyncFolderState.UNKNOWN
            status.state == "error" -> SyncFolderState.FAILED
            status.state.startsWith("sync") -> SyncFolderState.SYNCING
            status.state.startsWith("scan") || status.state.startsWith("clean") ->
                SyncFolderState.SCANNING
            status.failedItems > 0 -> SyncFolderState.FAILED
            status.state != "idle" -> SyncFolderState.UNKNOWN
            status.needBytes > 0 || status.needItems > 0 -> SyncFolderState.OUT_OF_SYNC
            else -> SyncFolderState.UP_TO_DATE
        }

    /** Never 100 while something is still missing. */
    fun percent(status: SyncFolderStatus): Int {
        if (status.globalBytes <= 0 || status.needBytes <= 0) {
            return if (status.needItems > 0) 99 else 100
        }
        val done = (status.globalBytes - status.needBytes).coerceAtLeast(0)
        return (done * 100.0 / status.globalBytes).toInt().coerceIn(0, 99)
    }

    fun shortId(id: String): String = id.substringBefore('-')

    fun folders(json: String): List<SyncFolder> =
        JSONArray(json).objects().map { folder ->
            val devices = folder.optJSONArray("devices")?.objects().orEmpty()
            SyncFolder(
                folder.getString("id"),
                folder.optString("label"),
                folder.optString("path"),
                folder.optBoolean("paused"),
                devices.map { it.getString("deviceID") },
                folder.optString("type"),
                devices.filter { it.optString("encryptionPassword").isNotEmpty() }
                    .map { it.getString("deviceID") }.toSet()
            )
        }

    fun folderStatus(json: String): SyncFolderStatus {
        val status = JSONObject(json)
        return SyncFolderStatus(
            status.optString("state"),
            status.optLong("globalBytes"),
            status.optLong("needBytes"),
            if (status.has("errors")) status.optInt("errors") else status.optInt("pullErrors"),
            status.optLong("needTotalItems"),
            status.optString("error"),
            status.optLong("receiveOnlyTotalItems")
        )
    }

    /** This device is listed among the devices; it is left out. */
    fun devices(json: String, connectionsJson: String, myId: String): List<SyncDevice> {
        val connections = JSONObject(connectionsJson).optJSONObject("connections")
        return JSONArray(json).objects().mapNotNull { device ->
            val id = device.getString("deviceID")
            if (id == myId) {
                return@mapNotNull null
            }
            SyncDevice(
                id,
                device.optString("name"),
                device.optBoolean("paused"),
                connections?.optJSONObject(id)?.optBoolean("connected") == true,
                device.optBoolean("untrusted")
            )
        }
    }

    fun pendingDevices(json: String): List<SyncPendingDevice> {
        val devices = JSONObject(json)
        return devices.keys().asSequence().map { id ->
            SyncPendingDevice(id, devices.optJSONObject(id)?.optString("name").orEmpty())
        }.toList().sortedBy { it.id }
    }

    fun pendingFolders(json: String): List<SyncPendingFolder> {
        val folders = JSONObject(json)
        return folders.keys().asSequence().flatMap { folderId ->
            val offeredBy = folders.optJSONObject(folderId)?.optJSONObject("offeredBy")
                ?: return@flatMap emptySequence()
            offeredBy.keys().asSequence().map { deviceId ->
                val offer = offeredBy.getJSONObject(deviceId)
                SyncPendingFolder(
                    folderId,
                    offer.optString("label"),
                    deviceId,
                    offer.optBoolean("receiveEncrypted"),
                    offer.optBoolean("remoteEncrypted")
                )
            }
        }.toList().sortedWith(compareBy({ it.id }, { it.deviceId }))
    }

    /**
     * The devices of a folder after a change. Entries that stay are kept as they were, as they can
     * hold an encryption password. New ones name every such field, as Syncthing reads a patched
     * list over the old one and would leave a neighbour's password in a field that is missing.
     */
    fun sharedDevices(
        folderJson: String,
        deviceIds: Collection<String>,
        /** New encryption passwords; a device that is not named keeps the one it has. */
        passwords: Map<String, String> = emptyMap()
    ): JSONArray {
        val existing = JSONObject(folderJson).optJSONArray("devices")?.objects()
            ?.associateBy { it.getString("deviceID") } ?: emptyMap()
        val result = JSONArray()
        for (id in deviceIds) {
            val device = existing[id] ?: JSONObject()
                .put("deviceID", id)
                .put("introducedBy", "")
                .put("encryptionPassword", "")
            passwords[id]?.let { device.put("encryptionPassword", it) }
            result.put(device)
        }
        return result
    }

    fun deviceIds(folderJson: String): List<String> =
        JSONObject(folderJson).optJSONArray("devices")?.objects()?.map { it.getString("deviceID") }
            ?: emptyList()

    private fun JSONArray.objects(): List<JSONObject> = List(length()) { getJSONObject(it) }
}
