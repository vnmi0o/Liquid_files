/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class SidebarLayoutTest {
    private fun header(section: SidebarSection) = "#${section.name}"

    private fun assemble(
        favorites: List<String> = emptyList(),
        pinned: List<String> = emptyList(),
        locations: List<String> = emptyList(),
        menu: List<String> = emptyList()
    ) = SidebarLayout.assemble(favorites, pinned, locations, menu, header = ::header)

    @Test
    fun fullSidebar_hasSectionsInOrderThenDividerAndMenu() {
        val result = assemble(
            favorites = listOf("DCIM", "Downloads"), pinned = listOf("Screenshots"),
            locations = listOf("Internal storage", "Add storage"), menu = listOf("Settings", "About")
        )
        assertEquals(
            listOf(
                "#FAVORITES", "DCIM", "Downloads", "#PINNED", "Screenshots", "#LOCATIONS",
                "Internal storage", "Add storage", null, "Settings", "About"
            ),
            result
        )
    }

    @Test
    fun emptyPinned_hidesItsHeader() {
        val result = assemble(favorites = listOf("DCIM"), locations = listOf("Internal storage"))
        assertEquals(listOf("#FAVORITES", "DCIM", "#LOCATIONS", "Internal storage"), result)
    }

    @Test
    fun emptyFavorites_hidesItsHeader() {
        val result = assemble(pinned = listOf("Work"), locations = listOf("Internal storage"))
        assertEquals(listOf("#PINNED", "Work", "#LOCATIONS", "Internal storage"), result)
    }

    @Test
    fun givenOrder_isFollowedAndStillHidesEmptySections() {
        val result = SidebarLayout.assemble(
            favorites = listOf("DCIM"), pinned = emptyList(),
            locations = listOf("Internal storage"), menu = listOf("Settings"),
            order = listOf(
                SidebarSection.LOCATIONS, SidebarSection.PINNED, SidebarSection.FAVORITES
            ),
            header = ::header
        )
        assertEquals(
            listOf("#LOCATIONS", "Internal storage", "#FAVORITES", "DCIM", null, "Settings"),
            result
        )
    }

    @Test
    fun menuOnly_hasNoLeadingDivider() {
        assertEquals(listOf("Settings"), assemble(menu = listOf("Settings")))
    }

    @Test
    fun nothingAtAll_isEmpty() {
        assertEquals(emptyList<String?>(), assemble())
    }

    @Test
    fun noMenu_hasNoTrailingDivider() {
        val result = assemble(locations = listOf("Internal storage"))
        assertEquals(listOf("#LOCATIONS", "Internal storage"), result)
    }

    private fun fold(items: List<String?>, vararg folded: String) =
        SidebarLayout.foldSections(items, { it.startsWith("#") }, { it in folded })

    @Test
    fun foldedSection_keepsItsHeaderAndEverythingOutsideIt() {
        val items = listOf("Home", "#FAVORITES", "DCIM", "#LOCATIONS", "SD", null, "Settings")
        assertEquals(
            listOf("Home", "#FAVORITES", "#LOCATIONS", "SD", null, "Settings"),
            fold(items, "#FAVORITES")
        )
        assertEquals(
            listOf("Home", "#FAVORITES", "DCIM", "#LOCATIONS", null, "Settings"),
            fold(items, "#LOCATIONS")
        )
        assertEquals(items, fold(items))
    }
}
