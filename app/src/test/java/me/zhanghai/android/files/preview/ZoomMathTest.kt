/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.preview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ZoomMathTest {
    @Test
    fun panStaysInside() {
        assertEquals(-1000f, ZoomMath.minPan(1000, 2f), 0f)
        assertEquals(0f, ZoomMath.clampPan(50f, 1000, 2f), 0f)
        assertEquals(-1000f, ZoomMath.clampPan(-1200f, 1000, 2f), 0f)
        assertEquals(0f, ZoomMath.clampPan(-300f, 1000, 1f), 0f)
    }

    @Test
    fun theFocusStaysUnderTheFingers() {
        val pan = ZoomMath.panForZoom(-100f, 300f, 2f, 3f)
        assertEquals((300f + 100f) / 2f, (300f - pan) / 3f, 0.001f)
    }

    @Test
    fun theListScrollsOnlyForWhatPanningCannotReach() {
        assertEquals(0, ZoomMath.scrollFor(-500f, 1000, 2f))
        assertEquals(-5, ZoomMath.scrollFor(9f, 1000, 2f))
        assertEquals(5, ZoomMath.scrollFor(-1009f, 1000, 2f))
        // At its normal size there is nothing to pan.
        assertEquals(7, ZoomMath.scrollFor(-7f, 1000, 1f))
    }

    @Test
    fun visiblePartIsRelativeToTheChild() {
        // Shown: 250 to 750 of the list.
        assertEquals(150..650, ZoomMath.visiblePart(100f, 2000f, -500f, 1000, 2f))
        assertEquals(0..350, ZoomMath.visiblePart(400f, 2000f, -500f, 1000, 2f))
        assertNull(ZoomMath.visiblePart(0f, 250f, -500f, 1000, 2f))
    }
}
