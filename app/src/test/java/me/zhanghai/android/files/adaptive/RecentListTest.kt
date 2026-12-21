/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import org.junit.Assert.assertEquals
import org.junit.Test

class RecentListTest {
    private fun record(list: List<String>, item: String, max: Int = 3) =
        RecentList.record(list, item, max) { it }

    @Test
    fun newItem_goesFirst() {
        assertEquals(listOf("c", "a", "b"), record(listOf("a", "b"), "c"))
    }

    @Test
    fun existingItem_movesToFrontWithoutDuplicate() {
        assertEquals(listOf("b", "a", "c"), record(listOf("a", "b", "c"), "b"))
    }

    @Test
    fun overflow_dropsTheOldest() {
        assertEquals(listOf("d", "a", "b"), record(listOf("a", "b", "c"), "d"))
    }

    @Test
    fun revisitingWhenFull_dropsNothing() {
        assertEquals(listOf("c", "a", "b"), record(listOf("a", "b", "c"), "c"))
    }

    @Test
    fun emptyList_holdsTheItem() {
        assertEquals(listOf("a"), record(emptyList(), "a"))
    }

    @Test
    fun nonPositiveMax_isEmpty() {
        assertEquals(emptyList<String>(), record(listOf("a"), "b", max = 0))
    }

    @Test
    fun keyDecidesIdentity_notTheWholeItem() {
        val result = RecentList.record(listOf("a:1", "b:1"), "a:2", 5) { it.substringBefore(':') }
        assertEquals(listOf("a:2", "b:1"), result)
    }
}
