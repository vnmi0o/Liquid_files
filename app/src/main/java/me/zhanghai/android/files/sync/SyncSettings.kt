/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.sync

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Reads Syncthing's settings, and makes the changes that are sent back as a PATCH. */
object SyncSettings {
    const val TYPE_ENCRYPTED = "receiveencrypted"

    const val VERSIONS_OFF = ""
    const val VERSIONS_TRASH = "trashcan"
    const val VERSIONS_SIMPLE = "simple"
    const val VERSIONS_STAGGERED = "staggered"
    const val VERSIONS_EXTERNAL = "external"

    const val SECONDS_PER_DAY = 86400L

    /** What Syncthing's web page starts with. */
    private val VERSION_DEFAULTS = mapOf(
        VERSIONS_TRASH to mapOf("cleanoutDays" to "0"),
        VERSIONS_SIMPLE to mapOf("keep" to "5", "cleanoutDays" to "0"),
        VERSIONS_STAGGERED to mapOf("maxAge" to "31536000")
    )

    /** Settings that are never read into a screen; what is not sent back stays as it is. */
    fun withoutSecrets(settings: JSONObject): JSONObject =
        JSONObject(settings.toString()).apply {
            remove("apiKey")
            remove("password")
        }

    fun isEncrypted(folder: JSONObject): Boolean = folder.optString("type") == TYPE_ENCRYPTED

    fun versionsType(folder: JSONObject): String =
        folder.optJSONObject("versioning")?.optString("type").orEmpty()
            .let { if (it == "none") VERSIONS_OFF else it }

    fun versionsValue(folder: JSONObject, name: String): String =
        folder.optJSONObject("versioning")?.optString(name).orEmpty()

    fun versionsParam(folder: JSONObject, name: String): String =
        folder.optJSONObject("versioning")?.optJSONObject("params")?.optString(name)
            .orEmpty()
            .ifEmpty { VERSION_DEFAULTS[versionsType(folder)]?.get(name).orEmpty() }

    fun withVersionsType(folder: JSONObject, type: String): JSONObject =
        withVersions(folder) { versions, params ->
            versions.put("type", type)
            VERSION_DEFAULTS[type]?.forEach { (name, value) ->
                if (!params.has(name)) {
                    params.put(name, value)
                }
            }
        }

    /** Syncthing only takes parameters that are strings. */
    fun withVersionsParam(folder: JSONObject, name: String, value: String): JSONObject =
        withVersions(folder) { _, params -> params.put(name, value) }

    fun withVersionsValue(folder: JSONObject, name: String, value: Any): JSONObject =
        withVersions(folder) { versions, _ -> versions.put(name, value) }

    /** Always the whole object: what is left out of it goes back to its default. */
    private fun withVersions(
        folder: JSONObject,
        change: (JSONObject, JSONObject) -> Unit
    ): JSONObject {
        val versions =
            folder.optJSONObject("versioning")?.let { JSONObject(it.toString()) } ?: JSONObject()
        val params = versions.optJSONObject("params") ?: JSONObject()
        versions.put("params", params)
        change(versions, params)
        return JSONObject().put("versioning", versions)
    }

    fun strings(settings: JSONObject, name: String): List<String> =
        settings.optJSONArray(name)?.let { strings(it) } ?: emptyList()

    fun strings(array: JSONArray): List<String> = List(array.length()) { array.getString(it) }

    /** One per line or, as on the web page, separated by commas. */
    fun splitList(text: String): List<String> =
        text.split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }

    fun isAddress(text: String): Boolean {
        val scheme = text.substringBefore("://", "")
        return scheme.isNotEmpty() && text.length > scheme.length + 3 &&
            text.none { it.isWhitespace() }
    }

    fun patternLines(text: String): List<String> =
        text.replace("\r\n", "\n").split('\n').dropLastWhile { it.isBlank() }

    fun patternCount(lines: List<String>): Int =
        lines.count { it.isNotBlank() && !it.trimStart().startsWith("//") }

    private val SIZE = Regex("""^(\d+(?:[.,]\d+)?)\s*(%|[kKmMgGtT][bB]?)?$""")

    /** Null if [text] is not a size. A unit is needed, unless it is zero. */
    fun parseSize(text: String): JSONObject? {
        val match = SIZE.matchEntire(text.trim()) ?: return null
        val value = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        val unit = when (match.groupValues[2].take(1).lowercase()) {
            "" -> if (value == 0.0) "%" else return null
            "%" -> if (value <= 100) "%" else return null
            "k" -> "kB"
            "m" -> "MB"
            "g" -> "GB"
            else -> "TB"
        }
        return JSONObject().put("value", value).put("unit", unit)
    }

    fun formatSize(size: JSONObject?): String {
        val value = size?.optDouble("value", 0.0) ?: 0.0
        val number = if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
        return "$number ${size?.optString("unit").orEmpty()}".trim()
    }

    enum class TimeUnit(val seconds: Long) {
        DAYS(SECONDS_PER_DAY), HOURS(3600), MINUTES(60), SECONDS(1)
    }

    /** The largest unit that says [seconds] in a whole number. */
    fun timeUnit(seconds: Long): TimeUnit =
        TimeUnit.entries.first { seconds % it.seconds == 0L }
}

/** What can be typed for a setting. */
enum class SyncInput {
    TEXT, NUMBER, SIZE, PATTERNS, DEVICE_ADDRESSES, LISTEN_ADDRESSES, DISCOVERY_SERVERS,
    NETWORKS, PASSWORD, JSON;

    val isMultiLine: Boolean
        get() = this == PATTERNS || this == DEVICE_ADDRESSES || this == LISTEN_ADDRESSES ||
            this == DISCOVERY_SERVERS || this == NETWORKS || this == JSON

    fun accepts(text: String, min: Long = 0, max: Long = Long.MAX_VALUE): Boolean =
        when (this) {
            TEXT, PATTERNS, PASSWORD -> true
            NETWORKS -> SyncSettings.splitList(text).all { NETWORK.matches(it) }
            JSON -> try {
                JSONObject(text)
                true
            } catch (e: JSONException) {
                false
            }
            NUMBER -> text.trim().toLongOrNull()?.let { it in min..max } == true
            SIZE -> SyncSettings.parseSize(text) != null
            DEVICE_ADDRESSES -> acceptsList(text, "dynamic")
            LISTEN_ADDRESSES -> acceptsList(text, "default")
            DISCOVERY_SERVERS -> acceptsList(text, "default", "default-v4", "default-v6")
        }

    private fun acceptsList(text: String, vararg words: String): Boolean =
        SyncSettings.splitList(text).all { it in words || SyncSettings.isAddress(it) }

    private companion object {
        /** An address and the length of its prefix; ! in front refuses the network. */
        val NETWORK = Regex("""!?[0-9a-fA-F.:]+/\d{1,3}""")
    }
}
