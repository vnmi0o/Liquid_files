/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.navigation

enum class SidebarSection {
    FAVORITES,
    PINNED,
    LOCATIONS
}

object SidebarLayout {
    /**
     * Orders the sidebar: the sections in [order] (Favorites, Pinned, Locations by default), then
     * a divider and the menu entries. Empty sections disappear; a null in the result is a divider.
     */
    fun <T : Any> assemble(
        favorites: List<T>,
        pinned: List<T>,
        locations: List<T>,
        menu: List<T>,
        order: List<SidebarSection> = SidebarSection.entries,
        header: (SidebarSection) -> T
    ): List<T?> {
        val result = mutableListOf<T?>()
        for (section in order) {
            val items = when (section) {
                SidebarSection.FAVORITES -> favorites
                SidebarSection.PINNED -> pinned
                SidebarSection.LOCATIONS -> locations
            }
            if (items.isNotEmpty()) {
                result += header(section)
                result += items
            }
        }
        if (menu.isNotEmpty()) {
            if (result.isNotEmpty()) {
                result += null
            }
            result += menu
        }
        return result
    }

    /** Drops the entries of folded sections; a divider ends the section above it. */
    fun <T : Any> foldSections(
        items: List<T?>,
        isHeader: (T) -> Boolean,
        isFolded: (T) -> Boolean
    ): List<T?> {
        var folded = false
        return items.filter { item ->
            when {
                item == null -> {
                    folded = false
                    true
                }
                isHeader(item) -> {
                    folded = isFolded(item)
                    true
                }
                else -> !folded
            }
        }
    }
}
