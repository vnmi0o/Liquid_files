/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.navigation

/** The order the user gave the sidebar. Pure, so it can be tested without Android. */
object SidebarOrder {
    /** Every section once: the saved ones first, then those the saved order does not know. */
    fun sections(saved: List<String>): List<SidebarSection> {
        val known = saved
            .mapNotNull { name -> SidebarSection.entries.find { it.name == name } }
            .distinct()
        return known + SidebarSection.entries.filterNot { it in known }
    }

    /** Sorts [items] by [savedKeys]; items the saved order does not know keep their order, last. */
    fun <T> sort(savedKeys: List<String>, items: List<T>, key: (T) -> String?): List<T> {
        val ranks = savedKeys.withIndex().associate { it.value to it.index }
        return items.sortedBy { ranks[key(it)] ?: Int.MAX_VALUE }
    }

    /**
     * The order to save after the visible entries were arranged as [visibleKeys]. Saved entries
     * that are not visible right now (switched off, filtered or unmounted) keep their place.
     */
    fun merge(savedKeys: List<String>, visibleKeys: List<String>): List<String> {
        val visible = visibleKeys.toSet()
        val queue = ArrayDeque(visibleKeys)
        val merged = savedKeys.distinct().map { if (it in visible) queue.removeFirst() else it }
        return merged + queue
    }
}
