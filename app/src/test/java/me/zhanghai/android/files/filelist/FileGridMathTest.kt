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
        assertEquals(2, FileGridMath.columns(366, 1f))
        assertEquals(5, FileGridMath.columns(876, 1f))
        assertEquals(6, FileGridMath.columns(1080, 1f))
        assertTrue(FileGridMath.columns(1080, 2f) < 6)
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
