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

    private val tops = intArrayOf(12, 60, 124)
    private val bottoms = intArrayOf(60, 108, 172)

    @Test
    fun rowAtFindsTheRowAndSplitsDividers() {
        assertEquals(0, GlassMenuMath.rowAt(30f, tops, bottoms, 8f))
        assertEquals(1, GlassMenuMath.rowAt(60f, tops, bottoms, 8f))
        // The gap from 108 to 124 is split in the middle.
        assertEquals(1, GlassMenuMath.rowAt(115f, tops, bottoms, 8f))
        assertEquals(2, GlassMenuMath.rowAt(117f, tops, bottoms, 8f))
    }

    @Test
    fun rowAtIsNothingOutside() {
        assertEquals(0, GlassMenuMath.rowAt(5f, tops, bottoms, 8f))
        assertEquals(-1, GlassMenuMath.rowAt(3f, tops, bottoms, 8f))
        assertEquals(2, GlassMenuMath.rowAt(180f, tops, bottoms, 8f))
        assertEquals(-1, GlassMenuMath.rowAt(181f, tops, bottoms, 8f))
        assertEquals(-1, GlassMenuMath.rowAt(0f, IntArray(0), IntArray(0), 8f))
    }

    @Test
    fun past() {
        assertEquals(-5f, GlassMenuMath.past(-5f, 100f), 0f)
        assertEquals(0f, GlassMenuMath.past(50f, 100f), 0f)
        assertEquals(20f, GlassMenuMath.past(120f, 100f), 0f)
    }

    @Test
    fun stretchMovesOnlyTheEdgeTowardsTheFinger() {
        val size = 400f
        val pivot = 350f
        for (stretch in floatArrayOf(20f, -20f)) {
            val scale = GlassMenuMath.stretchScale(stretch, size)
            val move = GlassMenuMath.stretchTranslation(stretch, size, pivot, scale)
            val start = pivot + (0f - pivot) * scale + move
            val end = pivot + (size - pivot) * scale + move
            assertEquals(if (stretch < 0f) -20f else 0f, start, 0.01f)
            assertEquals(if (stretch < 0f) size else size + 20f, end, 0.01f)
        }
    }

    @Test
    fun autoScrollGrowsTowardsTheEdges() {
        assertEquals(0f, GlassMenuMath.autoScroll(200f, 400f, 40f), 0f)
        assertEquals(-0.5f, GlassMenuMath.autoScroll(20f, 400f, 40f), 0.001f)
        assertEquals(0.5f, GlassMenuMath.autoScroll(380f, 400f, 40f), 0.001f)
        assertEquals(1f, GlassMenuMath.autoScroll(900f, 400f, 40f), 0f)
        assertEquals(-1f, GlassMenuMath.autoScroll(-500f, 400f, 40f), 0f)
    }

    @Test
    fun speedStretchIsCapped() {
        assertEquals(0f, GlassMenuMath.speedStretch(0f, 144f), 0f)
        assertEquals(0.22f, GlassMenuMath.speedStretch(-1_000_000f, 144f), 0f)
    }
}
