/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.settings

/** Which settings stay visible for a search query. Pure, so it can be tested without Android. */
object SettingsSearch {
    /** One setting (or one group heading when [isGroup]) with the text people can search for. */
    data class Entry(val id: Int, val parentId: Int?, val isGroup: Boolean, val text: String)

    /**
     * The ids to show. A blank query shows everything. A setting matches when every word of the
     * query appears in its text; a group stays when it matches itself or any child does, and
     * a group that matches itself shows all of its children.
     */
    fun visibleIds(query: String, entries: List<Entry>): Set<Int> {
        val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) {
            return entries.map { it.id }.toSet()
        }
        fun matches(entry: Entry): Boolean {
            val text = entry.text.lowercase()
            return words.all { it in text }
        }
        val visible = mutableSetOf<Int>()
        val matchingGroups = entries.filter { it.isGroup && matches(it) }.map { it.id }.toSet()
        for (entry in entries) {
            if (entry.isGroup) {
                continue
            }
            if (matches(entry) || entry.parentId in matchingGroups) {
                visible += entry.id
                entry.parentId?.let { visible += it }
            }
        }
        visible += matchingGroups
        return visible
    }
}
