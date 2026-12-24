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
    enum class Kind { FOLDER, DEVICE, OPTIONS, DEFAULT_FOLDER, DEFAULT_DEVICE }
}

/** The ignore patterns of a folder. With an [error], [lines] can be incomplete. */
class SyncIgnores(val lines: List<String>, val error: String?)

class SyncSettingsData(
    val values: JSONObject,
    /** Null if the folder cannot have any. */
    val ignores: SyncIgnores? = null,
    /** This device, for the options. */
    val self: JSONObject? = null,
    val needsRestart: Boolean = false,
    /** For the options: the web page's own settings, without its secrets. */
    val gui: JSONObject? = null,
    val ldap: JSONObject? = null
)

fun SyncClient.loadSettings(target: SyncSettingsTarget): SyncSettingsData {
    val values = JSONObject(get(settingsPath(target)))
    return when (target.kind) {
        SyncSettingsTarget.Kind.FOLDER -> SyncSettingsData(
            values,
            ignores = if (SyncSettings.isEncrypted(values)) null else loadIgnores(target.id)
        )
        SyncSettingsTarget.Kind.DEVICE, SyncSettingsTarget.Kind.DEFAULT_DEVICE ->
            SyncSettingsData(values)
        SyncSettingsTarget.Kind.DEFAULT_FOLDER -> SyncSettingsData(
            values,
            ignores = SyncIgnores(
                SyncSettings.strings(JSONObject(get(DEFAULT_IGNORES)), "lines"), null
            )
        )
        SyncSettingsTarget.Kind.OPTIONS -> SyncSettingsData(
            values,
            self = JSONObject(get(settingsPath(self()))),
            needsRestart =
                JSONObject(get("config/restart-required")).optBoolean("requiresRestart"),
            gui = SyncSettings.withoutSecrets(JSONObject(get("config/gui"))),
            ldap = JSONObject(get("config/ldap"))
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

/** [section] is options, gui or ldap. */
fun SyncClient.changeSection(section: String, change: JSONObject) {
    send("PATCH", "config/$section", change)
}

fun SyncClient.setDefaultIgnores(lines: List<String>) {
    send("PUT", DEFAULT_IGNORES, JSONObject().put("lines", JSONArray(lines)))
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
        SyncSettingsTarget.Kind.DEFAULT_FOLDER -> "config/defaults/folder"
        SyncSettingsTarget.Kind.DEFAULT_DEVICE -> "config/defaults/device"
    }

private const val DEFAULT_IGNORES = "config/defaults/ignores"
