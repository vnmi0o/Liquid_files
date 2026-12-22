/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import org.junit.Assert.assertEquals
import org.junit.Test

class CategoryGridMathTest {
    @Test
    fun columnsFollowTheWidthWithAMinimum() {
        assertEquals(3, CategoryGridMath.columns(342, 112, 3))
        assertEquals(8, CategoryGridMath.columns(1204, 136, 3))
        assertEquals(3, CategoryGridMath.columns(100, 136, 3))
    }

    @Test
    fun sideInsetCentresOnlyWideContent() {
        assertEquals(0, CategoryGridMath.sideInset(366, 720))
        assertEquals(262, CategoryGridMath.sideInset(1244, 720))
    }

    @Test
    fun headersTakeTheirOwnRow() {
        // Header, four cells, header, one cell; three columns.
        val rows = CategoryRows(7, 3) { it == 0 || it == 5 }

        assertEquals(5, rows.rowCount)
        assertEquals(listOf(0, 1, 4, 5, 6), (0 until rows.rowCount).map { rows.firstPosition(it) })
        assertEquals(1, rows.rowOf(3))
        assertEquals(2, rows.rowOf(4))
        assertEquals(2 * 10 + 3 * 100, rows.top(rows.rowCount, 10, 100))
        assertEquals(0, rows.rowAt(-5, 10, 100))
        assertEquals(1, rows.rowAt(109, 10, 100))
        assertEquals(2, rows.rowAt(110, 10, 100))
        assertEquals(4, rows.rowAt(10_000, 10, 100))
    }
}
