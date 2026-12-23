/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.sync

import android.os.Parcelable
import kotlinx.parcelize.Parcelize
import org.json.JSONArray
import org.json.JSONObject

@Parcelize
data class SyncSettingsTarget(val kind: Kind, val id: String = "") : Parcelable {
    enum class Kind { FOLDER, DEVICE, OPTIONS }
}

/** The ignore patterns of a folder. With an [error], [lines] can be incomplete. */
class SyncIgnores(val lines: List<String>, val error: String?)

class SyncSettingsData(
    val values: JSONObject,
    /** Null if the folder cannot have any. */
    val ignores: SyncIgnores? = null,
    /** This device, for the options. */
    val self: JSONObject? = null,
    val needsRestart: Boolean = false
)

fun SyncClient.loadSettings(target: SyncSettingsTarget): SyncSettingsData {
    val values = JSONObject(get(settingsPath(target)))
    return when (target.kind) {
        SyncSettingsTarget.Kind.FOLDER -> SyncSettingsData(
            values,
            ignores = if (SyncSettings.isEncrypted(values)) null else loadIgnores(target.id)
        )
        SyncSettingsTarget.Kind.DEVICE -> SyncSettingsData(values)
        SyncSettingsTarget.Kind.OPTIONS -> SyncSettingsData(
            values,
            self = JSONObject(get(settingsPath(self()))),
            needsRestart =
                JSONObject(get("config/restart-required")).optBoolean("requiresRestart")
        )
    }
}

/** [change] gets the settings as they are now, and returns only what is to be different. */
fun SyncClient.changeSettings(target: SyncSettingsTarget, change: (JSONObject) -> JSONObject) {
    val path = settingsPath(target)
    send("PATCH", path, change(JSONObject(get(path))))
}

fun SyncClient.renameSelf(name: String) {
    changeSettings(self()) { JSONObject().put("name", name) }
}

fun SyncClient.setIgnores(folderId: String, lines: List<String>) {
    send("POST", ignoresPath(folderId), JSONObject().put("ignore", JSONArray(lines)))
}

private fun SyncClient.loadIgnores(folderId: String): SyncIgnores {
    val ignores = JSONObject(get(ignoresPath(folderId)))
    return SyncIgnores(
        SyncSettings.strings(ignores, "ignore"),
        if (ignores.isNull("error")) null else ignores.optString("error").ifEmpty { null }
    )
}

private fun SyncClient.self() = SyncSettingsTarget(
    SyncSettingsTarget.Kind.DEVICE, JSONObject(get("system/status")).getString("myID")
)

private fun SyncClient.ignoresPath(folderId: String): String =
    "db/ignores?folder=${SyncClient.encode(folderId)}"

private fun SyncClient.settingsPath(target: SyncSettingsTarget): String =
    when (target.kind) {
        SyncSettingsTarget.Kind.FOLDER -> "config/folders/${SyncClient.encode(target.id)}"
        SyncSettingsTarget.Kind.DEVICE -> "config/devices/${SyncClient.encode(target.id)}"
        SyncSettingsTarget.Kind.OPTIONS -> "config/options"
    }
