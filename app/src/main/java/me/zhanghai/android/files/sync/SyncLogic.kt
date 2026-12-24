/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.sync

import org.json.JSONArray
import org.json.JSONObject

class SyncEvent(val id: Long, val type: String, val data: JSONObject?)

/** What has to be read again, and the folder statuses as the events left them. */
data class SyncUpdate(
    val statuses: Map<String, SyncFolderStatus>,
    val stale: Set<String> = emptySet(),
    val config: Boolean = false,
    val connections: Boolean = false,
    val pending: Boolean = false
)

object SyncEvents {
    /** The filter must stay the same, as each one has its own numbering. */
    const val TYPES = "StateChanged,FolderSummary,FolderErrors,FolderPaused,FolderResumed," +
        "ConfigSaved,PendingDevicesChanged,PendingFoldersChanged,DeviceConnected," +
        "DeviceDisconnected"

    fun read(json: String): List<SyncEvent> {
        val events = JSONArray(json)
        return List(events.length()) {
            val event = events.getJSONObject(it)
            SyncEvent(event.getLong("id"), event.getString("type"), event.optJSONObject("data"))
        }
    }

    /** True if Syncthing dropped events that came after [since]. */
    fun hasGap(since: Long, events: List<SyncEvent>): Boolean =
        events.isNotEmpty() && events.first().id > since + 1

    fun apply(statuses: Map<String, SyncFolderStatus>, events: List<SyncEvent>): SyncUpdate {
        val result = statuses.toMutableMap()
        val stale = mutableSetOf<String>()
        var config = false
        var connections = false
        var pending = false
        for (event in events) {
            val data = event.data
            val folder = data?.optString("folder").orEmpty()
            when (event.type) {
                "FolderSummary" -> data?.optJSONObject("summary")?.let {
                    result[folder] = SyncParser.folderStatus(it.toString())
                    stale -= folder
                }
                "StateChanged" -> {
                    val status = result[folder]
                    if (status != null) {
                        result[folder] = status.copy(
                            state = data!!.optString("to"), error = data.optString("error")
                        )
                    } else {
                        stale += folder
                    }
                }
                "FolderErrors" -> {
                    val status = result[folder]
                    val errors = data?.optJSONArray("errors")
                    if (status != null && errors != null) {
                        result[folder] = status.copy(failedItems = errors.length())
                    } else {
                        stale += folder
                    }
                }
                "FolderPaused" -> config = true
                "FolderResumed" -> {
                    config = true
                    stale += data?.optString("id").orEmpty()
                }
                "ConfigSaved" -> config = true
                "DeviceConnected", "DeviceDisconnected" -> connections = true
                "PendingDevicesChanged", "PendingFoldersChanged" -> pending = true
            }
        }
        return SyncUpdate(result, stale, config, connections, pending)
    }
}

object SyncDeviceIds {
    private val DASHED = Regex("""(?<![A-Z0-9-])(?:[A-Z2-7]{7}-){7}[A-Z2-7]{7}(?![A-Z0-9-])""")
    private val PLAIN = Regex("""(?<![A-Z0-9])[A-Z2-7]{56}(?![A-Z0-9])""")

    /** The first device ID in a text, such as one that was copied with words around it. */
    fun find(text: String): String? {
        val upper = text.uppercase()
        DASHED.find(upper)?.let { return it.value }
        val plain = PLAIN.find(upper)?.value
            ?: upper.filterNot { it == '-' || it.isWhitespace() }.takeIf { PLAIN.matches(it) }
        return plain?.chunked(7)?.joinToString("-")
    }
}

object SyncPaths {
    private const val MAX_NAME_LENGTH = 64
    private const val MAX_TRIES = 20
    private const val FORBIDDEN = "/\\:*?\"<>|"

    /** A directory name for a folder that another device named. */
    fun folderName(label: String, id: String): String =
        clean(label) ?: clean(id) ?: "Folder"

    private fun clean(text: String): String? =
        text.map { if (it in FORBIDDEN || it.isISOControl()) ' ' else it }
            .joinToString("")
            .replace(Regex(" +"), " ")
            .trimStart(' ', '.')
            .take(MAX_NAME_LENGTH)
            .trimEnd(' ', '.')
            .ifEmpty { null }

    private val VOLUME = Regex("""/storage/(emulated/\d+|self/primary|[^/]+)""")

    /** The top of a storage, or all of Syncthing's home: too much to be one folder. */
    fun isRoot(path: String, home: String): Boolean {
        val clean = path.trimEnd('/')
        return clean.isEmpty() || clean == "/storage" || clean == "/sdcard" ||
            VOLUME.matches(clean) ||
            (home.isNotEmpty() && clean.equals(home.trimEnd('/'), ignoreCase = true))
    }

    /** Shared storage does not tell upper from lower case. */
    fun isSame(path: String, other: String): Boolean =
        path.trimEnd('/').equals(other.trimEnd('/'), ignoreCase = true)

    /** The same directory, or one inside the other. */
    fun overlaps(path: String, other: String): Boolean {
        if (path.isEmpty() || other.isEmpty()) {
            return false
        }
        val first = path.trimEnd('/') + "/"
        val second = other.trimEnd('/') + "/"
        return first.startsWith(second, ignoreCase = true) ||
            second.startsWith(first, ignoreCase = true)
    }

    /** The first of `name`, `name 2`, `name 3` and so on under [root] that [isFree] accepts. */
    fun suggest(root: String, name: String, isFree: (String) -> Boolean): String? =
        (1..MAX_TRIES).asSequence()
            .map { if (it == 1) "$root/$name" else "$root/$name $it" }
            .firstOrNull(isFree)
}

/**
 * Syncthing's own lists of what was ignored. Entries name every field, as Syncthing reads a patched
 * list over the old one.
 */
object SyncIgnoreLists {
    /** The ignored folders of a device with one more, or null if it is there already. */
    fun addFolder(deviceJson: String, id: String, label: String, time: String): JSONArray? {
        val folders = folders(deviceJson)
        if (folders.any { it.getString("id") == id }) {
            return null
        }
        return JSONArray(folders + entry(time).put("id", id).put("label", label))
    }

    fun removeFolder(deviceJson: String, id: String): JSONArray =
        JSONArray(folders(deviceJson).filterNot { it.getString("id") == id })

    fun folders(deviceJson: String): List<JSONObject> =
        JSONObject(deviceJson).optJSONArray("ignoredFolders").objects()

    fun devices(configJson: String): List<JSONObject> =
        JSONObject(configJson).optJSONArray("remoteIgnoredDevices").objects()

    /** Changes [config] and returns true, unless the device is there already. */
    fun addDevice(config: JSONObject, id: String, name: String, time: String): Boolean {
        val devices = config.optJSONArray("remoteIgnoredDevices").objects()
        if (devices.any { it.getString("deviceID") == id }) {
            return false
        }
        val device = entry(time).put("deviceID", id).put("name", name).put("address", "")
        config.put("remoteIgnoredDevices", JSONArray(devices + device))
        return true
    }

    fun removeDevice(config: JSONObject, id: String): Boolean {
        val devices = config.optJSONArray("remoteIgnoredDevices").objects()
        val rest = devices.filterNot { it.getString("deviceID") == id }
        if (rest.size == devices.size) {
            return false
        }
        config.put("remoteIgnoredDevices", JSONArray(rest))
        return true
    }

    private fun entry(time: String) = JSONObject().put("time", time)

    private fun JSONArray?.objects(): List<JSONObject> =
        if (this == null) emptyList() else List(length()) { getJSONObject(it) }
}
