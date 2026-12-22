/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import org.junit.Assert.assertEquals
import org.junit.Test

class CategoryGridMathTest {
    @Test
    fun sideInsetCentresOnlyWideContent() {
        assertEquals(0, CategoryGridMath.sideInset(366, 720))
        assertEquals(262, CategoryGridMath.sideInset(1244, 720))
    }
}
