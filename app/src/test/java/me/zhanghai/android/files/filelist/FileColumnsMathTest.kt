/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import me.zhanghai.android.files.filelist.FileSortOptions.By
import me.zhanghai.android.files.filelist.FileSortOptions.Order
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class FileColumnsMathTest {
    @Test
    fun onlyWideListsHaveColumns() {
        assertNull(FileColumnsMath.widths(599, 1f))
        assertNotNull(FileColumnsMath.widths(600, 1f))
        assertNull(FileColumnsMath.widths(600, 2f))
        assertNotNull(FileColumnsMath.widths(1100, 2f))
    }

    @Test
    fun aSecondTapTurnsTheOrderOver() {
        val byName = FileSortOptions(By.NAME, Order.ASCENDING, true)
        assertEquals(By.NAME to Order.DESCENDING, FileColumnsMath.sort(byName, By.NAME))
        assertEquals(By.SIZE to Order.DESCENDING, FileColumnsMath.sort(byName, By.SIZE))
        assertEquals(By.TYPE to Order.ASCENDING, FileColumnsMath.sort(byName, By.TYPE))
        val bySize = FileSortOptions(By.SIZE, Order.DESCENDING, true)
        assertEquals(By.SIZE to Order.ASCENDING, FileColumnsMath.sort(bySize, By.SIZE))
    }
}
