/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class PopupPivotTest {
    @Test
    fun buttonGivesItsCentre() {
        assertEquals(176f, PopupPivot.pivot(952, 48, 800, 200, 0f), 0f)
    }

    @Test
    fun anchorOutsidePopupIsClamped() {
        assertEquals(200f, PopupPivot.pivot(1100, 48, 800, 200, 0f), 0f)
        assertEquals(0f, PopupPivot.pivot(100, 48, 800, 200, 0f), 0f)
    }

    @Test
    fun spanningRowUsesTheGivenPivot() {
        assertEquals(200f, PopupPivot.pivot(0, 1200, 24, 200, 200f), 0f)
    }

    @Test
    fun thirds() {
        assertEquals(0, PopupPivot.third(0f, 300))
        assertEquals(1, PopupPivot.third(150f, 300))
        assertEquals(2, PopupPivot.third(300f, 300))
    }
}
