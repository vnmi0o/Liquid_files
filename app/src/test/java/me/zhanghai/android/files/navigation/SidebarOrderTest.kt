/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class SidebarOrderTest {
    private fun sort(saved: List<String>, items: List<String>) =
        SidebarOrder.sort(saved, items) { it }

    @Test
    fun sections_withNothingSaved_areTheDefault() {
        assertEquals(
            listOf(SidebarSection.FAVORITES, SidebarSection.PINNED, SidebarSection.LOCATIONS),
            SidebarOrder.sections(emptyList())
        )
    }

    @Test
    fun sections_followTheSavedOrderAndAppendMissingOnes() {
        assertEquals(
            listOf(SidebarSection.LOCATIONS, SidebarSection.FAVORITES, SidebarSection.PINNED),
            SidebarOrder.sections(listOf("LOCATIONS"))
        )
    }

    @Test
    fun sections_ignoreUnknownAndRepeatedNames() {
        assertEquals(
            listOf(SidebarSection.PINNED, SidebarSection.FAVORITES, SidebarSection.LOCATIONS),
            SidebarOrder.sections(listOf("TAGS", "PINNED", "PINNED"))
        )
    }

    @Test
    fun sort_withNothingSaved_keepsTheOrder() {
        assertEquals(listOf("b", "a"), sort(emptyList(), listOf("b", "a")))
    }

    @Test
    fun sort_putsNewItemsLastInTheirOwnOrder() {
        assertEquals(
            listOf("c", "a", "x", "y"), sort(listOf("c", "a"), listOf("x", "a", "y", "c"))
        )
    }

    @Test
    fun sort_skipsSavedItemsThatAreGone() {
        assertEquals(listOf("b", "a"), sort(listOf("gone", "b", "a"), listOf("a", "b")))
    }

    @Test
    fun sort_neverDropsAnItem() {
        val items = listOf("a", "a", "b")
        assertEquals(items.size, sort(listOf("b"), items).size)
    }

    @Test
    fun merge_withNothingSaved_isTheVisibleOrder() {
        assertEquals(listOf("b", "a"), SidebarOrder.merge(emptyList(), listOf("b", "a")))
    }

    @Test
    fun merge_keepsHiddenItemsInPlace() {
        assertEquals(
            listOf("b", "hidden", "a"),
            SidebarOrder.merge(listOf("a", "hidden", "b"), listOf("b", "a"))
        )
    }

    @Test
    fun merge_placesANewItemWhereItWasDragged() {
        assertEquals(
            listOf("new", "a", "b"),
            SidebarOrder.merge(listOf("a", "b"), listOf("new", "a", "b"))
        )
    }

    @Test
    fun mergeThenSort_showsTheArrangedOrder() {
        val arranged = listOf("c", "new", "a")
        val saved = SidebarOrder.merge(listOf("a", "off", "c"), arranged)
        assertEquals(arranged, sort(saved, listOf("a", "c", "new")))
        assertEquals(
            listOf("c", "off", "a", "new"), sort(saved, listOf("a", "off", "c", "new"))
        )
    }
}
