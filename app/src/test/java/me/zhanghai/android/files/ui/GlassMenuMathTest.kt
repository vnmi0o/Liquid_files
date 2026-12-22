/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import me.zhanghai.android.files.ui.GlassMenuMath.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassMenuMathTest {
    // A 1080x2400 screen with 36px margins and bars already taken out.
    private val bounds = Rect(36, 136, 1044, 2200)

    @Test
    fun overflowButtonAtTopEndOpensDownAlignedToItsEnd() {
        val anchor = Rect(950, 150, 1030, 230)
        val placement = GlassMenuMath.place(anchor, 600, 800, bounds, 16)
        assertTrue(placement.below)
        assertFalse(placement.scrolls)
        assertEquals(Rect(430, 246, 1030, 1046), placement.rect)
    }

    @Test
    fun anchorAtStartAlignsToItsStart() {
        val anchor = Rect(60, 400, 140, 480)
        val placement = GlassMenuMath.place(anchor, 600, 300, bounds, 16)
        assertEquals(60, placement.rect.left)
    }

    @Test
    fun neverTouchesTheEdges() {
        val anchor = Rect(1040, 150, 1080, 230)
        val placement = GlassMenuMath.place(anchor, 600, 300, bounds, 16)
        assertEquals(bounds.right, placement.rect.right)
        val wide = GlassMenuMath.place(anchor, 5000, 300, bounds, 16)
        assertEquals(bounds.left, wide.rect.left)
        assertEquals(bounds.right, wide.rect.right)
    }

    @Test
    fun buttonAtBottomOpensUp() {
        val anchor = Rect(900, 2050, 1030, 2180)
        val placement = GlassMenuMath.place(anchor, 500, 400, bounds, 16)
        assertFalse(placement.below)
        assertEquals(2050 - 16, placement.rect.bottom)
        assertEquals(400, placement.rect.height)
    }

    @Test
    fun menuCoversItsButtonWhenNeitherSideHasRoom() {
        val short = Rect(36, 100, 2000, 1100)
        val anchor = Rect(1800, 600, 1900, 700)
        val placement = GlassMenuMath.place(anchor, 500, 900, short, 16)
        assertFalse(placement.scrolls)
        assertEquals(900, placement.rect.height)
        assertEquals(short.top, placement.rect.top)
    }

    @Test
    fun tallMenuScrollsInTheBiggerSpace() {
        val anchor = Rect(900, 1500, 1030, 1580)
        val placement = GlassMenuMath.place(anchor, 500, 5000, bounds, 16)
        assertFalse(placement.below)
        assertTrue(placement.scrolls)
        assertEquals(bounds.top, placement.rect.top)
        assertEquals(1500 - 16, placement.rect.bottom)
    }

    @Test
    fun springStartsAtZeroOvershootsAndSettles() {
        assertEquals(0f, GlassMenuMath.spring(0f), 0f)
        assertEquals(1f, GlassMenuMath.spring(1f), 0f)
        val peak = (1..99).maxOf { GlassMenuMath.spring(it / 100f) }
        assertTrue(peak > 1.02f && peak < 1.08f)
        assertEquals(1f, GlassMenuMath.spring(0.99f), 0.01f)
    }

    @Test
    fun window() {
        assertEquals(0f, GlassMenuMath.window(0.2f, 0.35f, 0.75f), 0f)
        assertEquals(0.5f, GlassMenuMath.window(0.55f, 0.35f, 0.75f), 0.0001f)
        assertEquals(1f, GlassMenuMath.window(0.9f, 0.35f, 0.75f), 0f)
    }
}
