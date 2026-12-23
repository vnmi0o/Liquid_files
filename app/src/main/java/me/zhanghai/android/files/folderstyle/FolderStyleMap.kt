/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.folderstyle

/**
 * What the user chose for one folder, as named values so that more (a custom icon) can be added
 * without converting what is already stored.
 */
data class FolderStyle(val attributes: Map<String, String>) {
    val color: String?
        get() = attributes[COLOR]

    val icon: String?
        get() = attributes[ICON]

    /** This style with [name] set to [value], or without it when [value] is null. */
    fun with(name: String, value: String?): FolderStyle =
        FolderStyle(if (value != null) attributes + (name to value) else attributes - name)

    companion object {
        const val COLOR = "color"
        const val ICON = "icon"

        val NONE = FolderStyle(emptyMap())
    }
}

/**
 * The styles of all folders by key, a path or URI, without Android so that it can be tested.
 *
 * One stored entry is `name=value;name=value|key`. Names and values hold none of `;=|`; the key is
 * everything after the first `|` and may hold anything.
 */
object FolderStyleMap {
    fun encode(styles: Map<String, FolderStyle>): Set<String> =
        styles.entries.mapTo(mutableSetOf()) { (key, style) ->
            style.attributes.entries.joinToString(";") { "${it.key}=${it.value}" } + "|" + key
        }

    fun decode(entries: Set<String>): Map<String, FolderStyle> {
        val styles = mutableMapOf<String, FolderStyle>()
        for (entry in entries) {
            val separator = entry.indexOf('|')
            if (separator < 0) {
                continue
            }
            val attributes = entry.substring(0, separator).split(';')
                .filter { '=' in it }
                .associate { it.substringBefore('=') to it.substringAfter('=') }
            if (attributes.isNotEmpty()) {
                styles[entry.substring(separator + 1)] = FolderStyle(attributes)
            }
        }
        return styles
    }

    fun set(
        styles: Map<String, FolderStyle>,
        keys: Collection<String>,
        name: String,
        value: String?
    ): Map<String, FolderStyle> {
        val result = styles.toMutableMap()
        for (key in keys) {
            val style = (result[key] ?: FolderStyle.NONE).with(name, value)
            if (style.attributes.isEmpty()) {
                result -= key
            } else {
                result[key] = style
            }
        }
        return result
    }

    /**
     * The folder at [from] is now at [to], taking the folders inside it along. With [replace],
     * [to] is a new place and whatever was remembered there is stale; without it, [to] already
     * existed (a merge) and keeps what it has.
     */
    fun moved(
        styles: Map<String, FolderStyle>,
        from: String,
        to: String,
        replace: Boolean
    ): Map<String, FolderStyle> {
        if (from == to) {
            return styles
        }
        val moving = styles.filterKeys { isWithin(it, from) }
        val result = styles.toMutableMap()
        result.keys.removeAll(moving.keys)
        if (replace) {
            result.keys.removeAll { isWithin(it, to) }
        }
        val fromLength = from.trimEnd('/').length
        for ((key, style) in moving) {
            val newKey = if (key == from) to else to.trimEnd('/') + key.substring(fromLength)
            if (replace || newKey !in result) {
                result[newKey] = style
            }
        }
        return result
    }

    /** Forgets the folder at [key] and the folders inside it. */
    fun removed(styles: Map<String, FolderStyle>, key: String): Map<String, FolderStyle> =
        styles.filterKeys { !isWithin(it, key) }

    private fun isWithin(key: String, folder: String): Boolean =
        key == folder || key.startsWith(folder.trimEnd('/') + "/")
}
