/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FileGridMathTest {
    @Test
    fun columnsFollowTheWidth() {
        assertEquals(2, FileGridMath.columns(200, 1f))
        assertEquals(3, FileGridMath.columns(360, 1f))
        assertEquals(3, FileGridMath.columns(412, 1f))
        assertEquals(6, FileGridMath.columns(876, 1f))
        assertEquals(8, FileGridMath.columns(1080, 1f))
        assertTrue(FileGridMath.columns(1080, 2f) < 8)
    }

    @Test
    fun phonesPinchToFiveColumns() {
        for (width in 360..430) {
            assertEquals(2..5, FileGridMath.columnRange(width, 1f, 72f))
        }
    }

    @Test
    fun smallTilesSayLess() {
        assertEquals(GridDetail.NAME, FileGridMath.detail(56f, 1f))
        assertEquals(GridDetail.SIZE, FileGridMath.detail(101f, 1f))
        assertEquals(GridDetail.NAME, FileGridMath.detail(101f, 2f))
        assertEquals(GridDetail.DATE_AND_SIZE, FileGridMath.detail(200f, 1f))
    }

    @Test
    fun picturesComeInAFewSizes() {
        assertEquals(192, FileGridMath.thumbnailWidth(0))
        assertEquals(192, FileGridMath.thumbnailWidth(192))
        assertEquals(288, FileGridMath.thumbnailWidth(193))
        assertEquals(972, FileGridMath.thumbnailWidth(5000))
    }

    @Test
    fun cellsAreEquallySpaced() {
        val columns = 5
        val insets = (0 until columns).map { FileGridMath.insets(it, columns, 1752, 32, 16) }
        assertEquals(32, insets.first().first)
        assertEquals(32, insets.last().second)
        for (column in 1 until columns) {
            assertEquals(16f, (insets[column - 1].second + insets[column].first).toFloat(), 1f)
        }
    }
}
