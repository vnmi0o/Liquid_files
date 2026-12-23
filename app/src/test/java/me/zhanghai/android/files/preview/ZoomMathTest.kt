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

    @Test
    fun belowFitTheListIsDrawnInTheMiddleAndNotScrolled() {
        assertEquals(100f, ZoomMath.panDown(-40f, 1000, 0.8f), 0.001f)
        assertEquals(100f, ZoomMath.panAcross(-40f, 1000, 0.8f, 200f, 16f), 0.001f)
        assertEquals(0, ZoomMath.scrollFor(100f, 1000, 0.8f))
        assertEquals(-40f, ZoomMath.panDown(-40f, 1000, 2f), 0f)
    }

    @Test
    fun aNarrowPageStaysInTheMiddleUntilItFillsTheWidth() {
        // A page 400 wide in a list 1000 wide.
        assertEquals(0f, ZoomMath.panAcross(-90f, 1000, 1f, 300f, 16f), 0.001f)
        assertEquals(-500f, ZoomMath.panAcross(0f, 1000, 2f, 300f, 16f), 0.001f)
        // Zoomed past the width, only the page and its margin can be reached.
        assertEquals(16f - 900f, ZoomMath.panAcross(0f, 1000, 3f, 300f, 16f), 0.001f)
        assertEquals(984f - 2100f, ZoomMath.panAcross(-5000f, 1000, 3f, 300f, 16f), 0.001f)
    }

    @Test
    fun aPageAsWideAsTheListKeepsItsSides() {
        assertEquals(0f, ZoomMath.panAcross(-50f, 1000, 1f, 16f, 16f), 0.001f)
        assertEquals(-16f, ZoomMath.panAcross(0f, 1000, 2f, 16f, 16f), 0.001f)
        assertEquals(-984f, ZoomMath.panAcross(-2000f, 1000, 2f, 16f, 16f), 0.001f)
    }

    @Test
    fun aPageThatOnlyJustFillsTheWidthCanBePanned() {
        for (size in listOf(720, 1080, 1752, 2800)) {
            for (pageWidth in 100..size - 32) {
                val zoom = (size - 32f) / pageWidth
                val inset = (size - pageWidth) / 2f
                ZoomMath.panAcross(0f, size, zoom, inset, 16f)
                ZoomMath.panAcross(-5000f, size, zoom * 1.000001f, inset, 16f)
            }
        }
    }

    @Test
    fun backAtFitAPageIsBroughtWhole() {
        assertEquals(-180, ZoomMath.scrollToShow(-168, 700, 12, 900))
        assertEquals(50, ZoomMath.scrollToShow(100, 950, 12, 900))
        assertEquals(0, ZoomMath.scrollToShow(50, 800, 12, 900))
        assertEquals(0, ZoomMath.scrollToShow(-100, 1000, 12, 900))
    }

    @Test
    fun zoomLimitsFollowTheWidthOfThePage() {
        assertEquals(ZoomMath.MIN_ZOOM, ZoomMath.coerceZoom(0.1f, 1f), 0f)
        assertEquals(5f, ZoomMath.coerceZoom(20f, 1f), 0f)
        assertEquals(8f, ZoomMath.coerceZoom(20f, 4f), 0f)
        assertEquals(2.5f, ZoomMath.doubleTapZoom(1f), 0f)
        assertEquals(3.2f, ZoomMath.doubleTapZoom(3.2f), 0f)
    }
}
