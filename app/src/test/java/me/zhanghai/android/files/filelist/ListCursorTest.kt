/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import org.junit.Assert.assertEquals
import org.junit.Test

class ListCursorTest {
    // Three columns, ten files: rows 0-2, 3-5, 6-8 and 9.
    private fun grid(index: Int, move: CursorMove, isRtl: Boolean = false, pageRows: Int = 1) =
        ListCursor.move(index, 10, move, { it % 3 }, true, isRtl, pageRows)

    // A month of four files, then a month of three: rows 0-2, 3, 4-6.
    private fun months(index: Int, move: CursorMove) =
        ListCursor.move(index, 7, move, { if (it < 4) it % 3 else (it - 4) % 3 }, true)

    @Test
    fun upAndDownKeepTheColumn() {
        assertEquals(4, grid(1, CursorMove.DOWN))
        assertEquals(1, grid(4, CursorMove.UP))
        assertEquals(1, grid(1, CursorMove.UP))
        assertEquals(9, grid(9, CursorMove.DOWN))
    }

    @Test
    fun downIntoAShortRowStopsAtItsEnd() {
        assertEquals(9, grid(8, CursorMove.DOWN))
        assertEquals(3, months(2, CursorMove.DOWN))
        assertEquals(6, months(3, CursorMove.END))
    }

    @Test
    fun shortRowsInTheMiddle() {
        assertEquals(4, months(3, CursorMove.DOWN))
        assertEquals(3, months(5, CursorMove.UP))
        assertEquals(0, months(3, CursorMove.UP))
    }

    @Test
    fun leftAndRightFollowTheLayoutDirection() {
        assertEquals(3, grid(2, CursorMove.RIGHT))
        assertEquals(1, grid(2, CursorMove.LEFT))
        assertEquals(1, grid(2, CursorMove.RIGHT, isRtl = true))
        assertEquals(0, grid(0, CursorMove.LEFT))
        assertEquals(9, grid(9, CursorMove.RIGHT))
    }

    @Test
    fun leftAndRightStayInAList() {
        assertEquals(2, ListCursor.move(2, 5, CursorMove.RIGHT, { 0 }, false))
        assertEquals(3, ListCursor.move(2, 5, CursorMove.DOWN, { 0 }, false))
    }

    @Test
    fun endsAndPages() {
        assertEquals(0, grid(7, CursorMove.HOME))
        assertEquals(9, grid(1, CursorMove.END))
        assertEquals(7, grid(1, CursorMove.PAGE_DOWN, pageRows = 2))
        assertEquals(1, grid(7, CursorMove.PAGE_UP, pageRows = 5))
        assertEquals(9, grid(2, CursorMove.PAGE_DOWN, pageRows = 5))
    }

    @Test
    fun aRemovedFileLeavesTheIndexInBounds() {
        assertEquals(9, grid(12, CursorMove.RIGHT))
        assertEquals(-1, ListCursor.move(0, 0, CursorMove.DOWN, { 0 }, false))
    }

    @Test
    fun rangeRunsEitherWayFromTheAnchor() {
        assertEquals(2..5, ListCursor.range(2, 5))
        assertEquals(1..2, ListCursor.range(2, 1))
    }
}
