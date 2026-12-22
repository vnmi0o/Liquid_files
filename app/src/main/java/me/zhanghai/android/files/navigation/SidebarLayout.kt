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
     * Orders the sidebar: Favorites, Pinned, Locations, then a divider and the menu entries.
     * Favorites and Pinned disappear when empty; a null in the result is a divider.
     */
    fun <T : Any> assemble(
        favorites: List<T>,
        pinned: List<T>,
        locations: List<T>,
        menu: List<T>,
        header: (SidebarSection) -> T
    ): List<T?> {
        val result = mutableListOf<T?>()
        if (favorites.isNotEmpty()) {
            result += header(SidebarSection.FAVORITES)
            result += favorites
        }
        if (pinned.isNotEmpty()) {
            result += header(SidebarSection.PINNED)
            result += pinned
        }
        if (locations.isNotEmpty()) {
            result += header(SidebarSection.LOCATIONS)
            result += locations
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
