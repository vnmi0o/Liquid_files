/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RubberBandTest {
    @Test
    fun noTravelNoOffset() {
        assertEquals(0f, RubberBand.offset(0f, 1000f), 0f)
        assertEquals(0f, RubberBand.offset(-10f, 1000f), 0f)
        assertEquals(0f, RubberBand.offset(10f, 0f), 0f)
    }

    @Test
    fun resistanceGrows() {
        val first = RubberBand.offset(100f, 1000f)
        val second = RubberBand.offset(200f, 1000f) - first
        assertTrue(first > 0f && first < 100f)
        assertTrue(second > 0f && second < first)
        assertTrue(RubberBand.offset(1_000_000f, 1000f) < 1000f)
    }

    @Test
    fun rawInvertsOffset() {
        assertEquals(300f, RubberBand.raw(RubberBand.offset(300f, 1000f), 1000f), 0.01f)
    }
}
