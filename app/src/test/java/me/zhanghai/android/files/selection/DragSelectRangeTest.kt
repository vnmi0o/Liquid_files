/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.selection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DragSelectRangeTest {
    private fun change(select: List<Int> = emptyList(), deselect: List<Int> = emptyList()) =
        SelectionChange(select, deselect)

    @Test
    fun draggingDownSelectsEachNewRowOnce() {
        val range = DragSelectRange(2, setOf(2))

        assertEquals(change(select = listOf(3, 4)), range.moveTo(4))
        assertEquals(change(select = listOf(5)), range.moveTo(5))
        assertTrue(range.moveTo(5).isEmpty)
    }

    @Test
    fun draggingBackDeselectsWhatTheDragAdded() {
        val range = DragSelectRange(2, setOf(2))
        range.moveTo(5)

        assertEquals(change(deselect = listOf(4, 5)), range.moveTo(3))
    }

    @Test
    fun crossingTheAnchorSwapsTheRange() {
        val range = DragSelectRange(5, setOf(5))
        range.moveTo(7)

        assertEquals(change(select = listOf(3, 4), deselect = listOf(6, 7)), range.moveTo(3))
    }

    @Test
    fun rowsSelectedBeforeTheDragAreLeftAlone() {
        val range = DragSelectRange(1, setOf(1, 3))

        assertEquals(change(select = listOf(2, 4)), range.moveTo(4))
        assertEquals(change(deselect = listOf(2, 4)), range.moveTo(1))
    }
}
