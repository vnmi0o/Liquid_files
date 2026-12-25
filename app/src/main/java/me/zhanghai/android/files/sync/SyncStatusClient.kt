/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.sync

import org.json.JSONArray
import org.json.JSONObject

/** The calls for what the status, activity and system screens show and do. All of them block. */

private fun id(value: String) = SyncClient.encode(value)

fun SyncClient.system(): SyncSystem = SyncStatusParser.system(get("system/status"))

fun SyncClient.connections(): SyncConnections =
    SyncStatusParser.connections(get("system/connections"), System.currentTimeMillis())

/** Of one folder or device, or of everything on this device. */
fun SyncClient.completion(folder: String? = null, device: String? = null): SyncCompletion {
    val query = listOfNotNull(
        folder?.let { "folder=${id(it)}" }, device?.let { "device=${id(it)}" }
    )
    return SyncStatusParser.completion(
        get("db/completion" + if (query.isEmpty()) "" else "?" + query.joinToString("&"))
    )
}

fun SyncClient.lastSeen(): Map<String, String> = SyncStatusParser.lastSeen(get("stats/device"))

fun SyncClient.needed(folder: String): List<SyncNeededFile> =
    SyncStatusParser.needed(get("db/need?folder=${id(folder)}&page=1&perpage=$PAGE"))

/** Costly for Syncthing, so asked for only while the device's screen is open. */
fun SyncClient.neededBy(folder: String, device: String): List<SyncNeededFile> =
    SyncStatusParser.needed(
        get("db/remoteneed?folder=${id(folder)}&device=${id(device)}&page=1&perpage=$PAGE")
    )

fun SyncClient.recentChanges(): List<SyncChange> =
    SyncStatusParser.changes(get("events/disk?since=0&limit=$PAGE&timeout=1"))

fun SyncClient.recentErrors(): List<SyncMessage> =
    SyncStatusParser.messages(get("system/error"), "errors")

fun SyncClient.clearErrors() {
    request("POST", "system/error/clear")
}

fun SyncClient.log(): List<SyncMessage> =
    SyncStatusParser.messages(get("system/log"), "messages")

/** The log level of each part of Syncthing; before version 2 only whether it is debugging. */
fun SyncClient.logLevels(): Map<String, String> =
    try {
        val levels = JSONObject(get("system/loglevels")).getJSONObject("levels")
        levels.keys().asSequence().sorted().associateWith { levels.getString(it) }
    } catch (e: SyncException) {
        if (e.kind != SyncException.Kind.FAILED) {
            throw e
        }
        val debug = JSONObject(get("system/debug"))
        val enabled = debug.optJSONArray("enabled")?.let { SyncSettings.strings(it) }.orEmpty()
        debug.getJSONObject("facilities").keys().asSequence().sorted()
            .associateWith { if (it in enabled) "DEBUG" else "INFO" }
    }

fun SyncClient.setLogLevel(facility: String, level: String) {
    try {
        send("POST", "system/loglevels", JSONObject().put(facility, level))
    } catch (e: SyncException) {
        if (e.kind != SyncException.Kind.FAILED) {
            throw e
        }
        val change = if (level == "DEBUG") "enable" else "disable"
        request("POST", "system/debug?$change=${id(facility)}")
    }
}

fun SyncClient.version(): JSONObject = JSONObject(get("system/version"))

fun SyncClient.paths(): JSONObject = JSONObject(get("system/paths"))

/** Devices that announce themselves nearby and are not added yet. */
fun SyncClient.nearbyDevices(): List<String> {
    val known = SyncParser.deviceIds(JSONObject().put("devices",
        JSONArray(get("config/devices"))).toString())
    val myId = system().myId
    return SyncStatusParser.discovered(get("system/discovery"))
        .filter { it != myId && it !in known }
        .sorted()
}

fun SyncClient.rescanAll() {
    request("POST", "db/scan", readTimeout = 30 * 60 * 1000)
}

/** Makes what this send only folder has the newest everywhere. */
fun SyncClient.override(folder: String) {
    request("POST", "db/override?folder=${id(folder)}")
}

/** Undoes what was changed on this device in a receive only folder. */
fun SyncClient.revert(folder: String) {
    request("POST", "db/revert?folder=${id(folder)}")
}

fun SyncClient.oldVersions(folder: String): Map<String, List<SyncOldVersion>> =
    SyncStatusParser.versions(get("folder/versions?folder=${id(folder)}"))

/** Returns what Syncthing could not restore, and why. */
fun SyncClient.restore(folder: String, versions: Collection<SyncOldVersion>): List<String> {
    val body = JSONObject()
    versions.forEach { body.put(it.path, it.versionTime) }
    val answer = JSONObject(request("POST", "folder/versions?folder=${id(folder)}", body.toString()))
    return answer.keys().asSequence().map { "$it: ${answer.optString(it)}" }.toList()
}

fun SyncClient.restart() {
    request("POST", "system/restart")
}

fun SyncClient.shutdown() {
    request("POST", "system/shutdown")
}

/** The newer version that can be installed, or null. */
fun SyncClient.upgradeAvailable(): String? {
    val upgrade = JSONObject(get("system/upgrade"))
    return if (upgrade.optBoolean("newer") || upgrade.optBoolean("majorNewer")) {
        upgrade.optString("latest")
    } else {
        null
    }
}

fun SyncClient.upgrade() {
    request("POST", "system/upgrade", readTimeout = 5 * 60 * 1000)
}

/** A zip of logs and settings for reporting a problem. */
fun SyncClient.supportBundle(): ByteArray = bytes("rest/debug/support", 2 * 60 * 1000)

/** A PNG of a QR code that says [text]. */
fun SyncClient.qrCode(text: String): ByteArray = bytes("qr/?text=${id(text)}")

private const val PAGE = 100

/** A need list this long may have been cut off. */
const val NEEDED_PAGE = PAGE
