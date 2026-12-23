/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.preview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewLayoutMathTest {
    @Test
    fun phoneGetsASheetToTheBottomEdge() {
        val card = PreviewLayoutMath.card(1280, 2800, 100, 80, 3.5f)
        assertTrue(card.isDocked)
        assertEquals(1280, card.width)
        assertEquals(2800, card.top + card.height)
        assertTrue(card.top > 100)
    }

    @Test
    fun tabletGetsACentredCardInsideTheBars() {
        for ((width, height) in listOf(1752 to 2800, 2800 to 1752)) {
            val card = PreviewLayoutMath.card(width, height, 64, 48, 2f)
            assertFalse(card.isDocked)
            assertEquals((width - card.width) / 2, card.left)
            assertTrue(card.top >= 64)
            assertTrue(card.top + card.height <= height - 48)
            assertTrue(card.width <= 960 * 2)
        }
    }

    @Test
    fun aWholePageFits() {
        // A4 in a wide box is as high as the box, in a tall box as wide as it.
        assertEquals(707, PreviewLayoutMath.fitPageWidth(1600, 1000, 1.414f))
        assertEquals(1000, PreviewLayoutMath.fitPageWidth(1000, 2000, 1.414f))
        // A landscape page.
        assertEquals(1000, PreviewLayoutMath.fitPageWidth(1000, 800, 0.707f))
    }

    @Test
    fun aVeryLongPageOrAnUnknownHeightGetsTheWidth() {
        assertEquals(1000, PreviewLayoutMath.fitPageWidth(1000, 800, 6f))
        assertEquals(1000, PreviewLayoutMath.fitPageWidth(1000, 0, 1.414f))
        assertEquals(1000, PreviewLayoutMath.fitPageWidth(1000, -50, 1.414f))
    }

    @Test
    fun paneNeedsRoom() {
        assertEquals(0, PreviewLayoutMath.paneWidthDp(366, 800))
        assertEquals(0, PreviewLayoutMath.paneWidthDp(800, 366))
        assertEquals(315, PreviewLayoutMath.paneWidthDp(876, 1400))
        assertEquals(440, PreviewLayoutMath.paneWidthDp(1400, 876))
    }
}
