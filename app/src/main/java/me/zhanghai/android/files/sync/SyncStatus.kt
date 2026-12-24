/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.sync

import org.json.JSONArray
import org.json.JSONObject

data class SyncServiceState(val name: String, val error: String?)

data class SyncSystem(
    val myId: String,
    val uptimeSeconds: Long,
    /** The home directory of Syncthing. */
    val home: String,
    val discovery: List<SyncServiceState>,
    val listeners: List<SyncServiceState>
)

data class SyncConnection(
    val id: String,
    val connected: Boolean,
    val address: String,
    val type: String,
    val crypto: String,
    val version: String,
    val inBytes: Long,
    val outBytes: Long
)

/** What was transferred in all, at [timeMillis]. */
data class SyncCounters(val inBytes: Long, val outBytes: Long, val timeMillis: Long) {
    /** Bytes received and sent per second since [previous]. */
    fun rates(previous: SyncCounters?): Pair<Long, Long> {
        val millis = timeMillis - (previous?.timeMillis ?: timeMillis)
        if (previous == null || millis <= 0) {
            return 0L to 0L
        }
        // A restart of Syncthing starts the counters again.
        fun rate(now: Long, before: Long) = ((now - before) * 1000 / millis).coerceAtLeast(0)
        return rate(inBytes, previous.inBytes) to rate(outBytes, previous.outBytes)
    }
}

data class SyncConnections(val devices: Map<String, SyncConnection>, val total: SyncCounters)

data class SyncCompletion(
    val percent: Int,
    val needBytes: Long,
    val needItems: Long,
    val remoteState: String
)

data class SyncNeededFile(val name: String, val size: Long)

/** A change that Syncthing saw on this device or got from another one. */
data class SyncChange(
    val time: String,
    val folder: String,
    val path: String,
    val action: String,
    val type: String,
    /** The short ID of who made it. */
    val modifiedBy: String,
    val remote: Boolean
)

data class SyncMessage(val time: String, val text: String)

data class SyncOldVersion(val path: String, val versionTime: String, val size: Long)

/** A file on its way, to this device or to [device]. */
data class SyncTransfer(
    val folder: String,
    val name: String,
    /** Null for a file that is being received. */
    val device: String?,
    val fraction: Float
) {
    val key: String
        get() = "${device.orEmpty()}\u0000$folder\u0000$name"
}

object SyncStatusParser {
    fun system(json: String): SyncSystem {
        val status = JSONObject(json)
        return SyncSystem(
            status.optString("myID"),
            status.optLong("uptime"),
            status.optString("tilde"),
            services(status.optJSONObject("discoveryStatus")),
            services(status.optJSONObject("connectionServiceStatus"))
        )
    }

    private fun services(status: JSONObject?): List<SyncServiceState> =
        status?.keys()?.asSequence()?.map {
            val service = status.optJSONObject(it)
            val error = service?.takeUnless { service -> service.isNull("error") }
                ?.optString("error")?.ifEmpty { null }
            SyncServiceState(it, error)
        }?.toList()?.sortedBy { it.name } ?: emptyList()

    fun connections(json: String, timeMillis: Long): SyncConnections {
        val answer = JSONObject(json)
        val connections = answer.optJSONObject("connections") ?: JSONObject()
        val devices = connections.keys().asSequence().associateWith { id ->
            val connection = connections.getJSONObject(id)
            SyncConnection(
                id,
                connection.optBoolean("connected"),
                connection.optString("address"),
                connection.optString("type"),
                connection.optString("crypto"),
                connection.optString("clientVersion"),
                connection.optLong("inBytesTotal"),
                connection.optLong("outBytesTotal")
            )
        }
        val total = answer.optJSONObject("total")
        return SyncConnections(
            devices,
            SyncCounters(
                total?.optLong("inBytesTotal") ?: 0, total?.optLong("outBytesTotal") ?: 0,
                timeMillis
            )
        )
    }

    fun completion(json: String): SyncCompletion {
        val completion = JSONObject(json)
        val needBytes = completion.optLong("needBytes")
        val needItems = completion.optLong("needItems") + completion.optLong("needDeletes")
        val percent = completion.optDouble("completion", 100.0).toInt().coerceIn(0, 100)
        return SyncCompletion(
            // Never 100 while something is still missing.
            if (percent == 100 && (needBytes > 0 || needItems > 0)) 99 else percent,
            needBytes, needItems, completion.optString("remoteState")
        )
    }

    /** When each device was last seen; devices never seen are left out. */
    fun lastSeen(json: String): Map<String, String> {
        val devices = JSONObject(json)
        return devices.keys().asSequence().mapNotNull { id ->
            val time = devices.optJSONObject(id)?.optString("lastSeen").orEmpty()
            // Go's zero time, or the start of the Unix epoch.
            if (time.isEmpty() || time.startsWith("0001") || time.startsWith("1970")) {
                null
            } else {
                id to time
            }
        }.toMap()
    }

    /** The answer of db/need, the files being fetched first, or of db/remoteneed. */
    fun needed(json: String): List<SyncNeededFile> {
        val answer = JSONObject(json)
        return listOf("progress", "queued", "rest", "files").flatMap { name ->
            answer.optJSONArray(name)?.objects()?.map {
                SyncNeededFile(it.optString("name"), it.optLong("size"))
            } ?: emptyList()
        }
    }

    fun changes(json: String): List<SyncChange> =
        JSONArray(json).objects().mapNotNull { event ->
            val data = event.optJSONObject("data") ?: return@mapNotNull null
            SyncChange(
                event.optString("time"),
                data.optString("folder").ifEmpty { data.optString("folderID") },
                data.optString("path"),
                data.optString("action"),
                data.optString("type"),
                data.optString("modifiedBy"),
                event.optString("type") == "RemoteChangeDetected"
            )
        }.asReversed()

    /** Recent errors or log lines, newest first. */
    fun messages(json: String, name: String): List<SyncMessage> =
        JSONObject(json).optJSONArray(name)?.objects()?.map {
            SyncMessage(it.optString("when"), it.optString("message"))
        }?.asReversed() ?: emptyList()

    fun versions(json: String): Map<String, List<SyncOldVersion>> {
        val files = JSONObject(json)
        return files.keys().asSequence().sorted().associateWith { path ->
            files.getJSONArray(path).objects().map {
                SyncOldVersion(path, it.optString("versionTime"), it.optLong("size"))
            }.sortedByDescending { it.versionTime }
        }
    }

    /** IDs of devices that announced themselves nearby. */
    fun discovered(json: String): List<String> = JSONObject(json).keys().asSequence().toList()

    private fun JSONArray.objects(): List<JSONObject> = List(length()) { getJSONObject(it) }
}

/**
 * Follows the files in transfer from Syncthing's events: DownloadProgress names all that is being
 * received, RemoteDownloadProgress how many blocks a device has of each file.
 */
class SyncTransferTracker(
    /** The size of a file that a device still needs, or null if it is not known. */
    private val sizeOf: (device: String, folder: String, name: String) -> Long?
) {
    private val transfers = LinkedHashMap<String, SyncTransfer>()

    val current: List<SyncTransfer>
        get() = transfers.values.sortedByDescending { it.fraction }

    /** Returns the transfers that have just finished. */
    fun apply(events: List<SyncEvent>): List<SyncTransfer> {
        val finished = mutableListOf<SyncTransfer>()
        for (event in events) {
            val data = event.data
            when (event.type) {
                "DownloadProgress" -> applyDownloads(data)
                "RemoteDownloadProgress" -> data?.let { applyUploads(it, finished) }
                "ItemFinished" -> if (data != null && data.isNull("error")) {
                    val key = SyncTransfer(
                        data.optString("folder"), data.optString("item"), null, 1f
                    )
                    transfers.remove(key.key)?.let { finished += it.copy(fraction = 1f) }
                }
            }
        }
        return finished
    }

    private fun applyDownloads(data: JSONObject?) {
        val keys = mutableSetOf<String>()
        data?.keys()?.forEach { folder ->
            val files = data.optJSONObject(folder) ?: return@forEach
            files.keys().forEach { name ->
                val file = files.getJSONObject(name)
                val total = file.number("bytesTotal")
                val done = file.number("bytesDone")
                val fraction = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
                val transfer = SyncTransfer(folder, name, null, fraction)
                keys += transfer.key
                transfers[transfer.key] = transfer
            }
        }
        // What is no longer named has finished or failed; ItemFinished tells which.
        transfers.values.removeAll { it.device == null && it.key !in keys && it.fraction < 0.999f }
    }

    private fun applyUploads(data: JSONObject, finished: MutableList<SyncTransfer>) {
        val device = data.optString("device")
        val folder = data.optString("folder")
        val state = data.optJSONObject("state") ?: JSONObject()
        val keys = mutableSetOf<String>()
        state.keys().forEach { name ->
            val size = sizeOf(device, folder, name) ?: return@forEach
            val blocks = state.optLong(name)
            val fraction = if (size > 0) {
                (blocks * blockSize(size).toFloat() / size).coerceIn(0f, 1f)
            } else {
                0f
            }
            val transfer = SyncTransfer(folder, name, device, fraction)
            keys += transfer.key
            transfers[transfer.key] = transfer
        }
        val gone = transfers.values.filter {
            it.device == device && it.folder == folder && it.key !in keys
        }
        for (transfer in gone) {
            transfers.remove(transfer.key)
            // A file that left the report when nearly all of it was there is done.
            if (transfer.fraction >= DONE_FRACTION) {
                finished += transfer.copy(fraction = 1f)
            }
        }
    }

    private fun JSONObject.number(name: String): Long =
        if (has(name)) optLong(name) else optLong(name.replaceFirstChar { it.uppercaseChar() })

    companion object {
        const val TYPES = "DownloadProgress,RemoteDownloadProgress,ItemFinished"

        private const val DONE_FRACTION = 0.8f

        /** Syncthing's block size: the smallest that splits a file into fewer than 2000. */
        fun blockSize(fileSize: Long): Long {
            var size = 128L * 1024
            while (size < 16L * 1024 * 1024 && fileSize >= 2000 * size) {
                size *= 2
            }
            return size
        }
    }
}
