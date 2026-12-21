/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// Cases drafted by DeepSeek and reviewed by hand; one wrong expectation in the combined-pipeline
// test (blockAlpha at 30% collapse is 0.5, not 1) was corrected.
class CollapseMathTest {
    private val eps = 1e-6f

    // collapsedFraction

    @Test
    fun collapsedFraction_expanded_isZero() {
        assertEquals(0f, CollapseMath.collapsedFraction(0, 1000), eps)
    }

    @Test
    fun collapsedFraction_halfway_isHalf() {
        assertEquals(0.5f, CollapseMath.collapsedFraction(-500, 1000), eps)
    }

    @Test
    fun collapsedFraction_fullRange_isOne() {
        assertEquals(1f, CollapseMath.collapsedFraction(-1000, 1000), eps)
    }

    @Test
    fun collapsedFraction_overshoot_clampsToOne() {
        assertEquals(1f, CollapseMath.collapsedFraction(-1500, 1000), eps)
        assertEquals(1f, CollapseMath.collapsedFraction(-2500, 1000), eps)
    }

    @Test
    fun collapsedFraction_positiveOffset_clampsToZero() {
        assertEquals(0f, CollapseMath.collapsedFraction(250, 1000), eps)
        assertEquals(0f, CollapseMath.collapsedFraction(1000, 1000), eps)
    }

    @Test
    fun collapsedFraction_zeroOrNegativeRange_isZero() {
        assertEquals(0f, CollapseMath.collapsedFraction(-500, 0), eps)
        assertEquals(0f, CollapseMath.collapsedFraction(0, 0), eps)
        assertEquals(0f, CollapseMath.collapsedFraction(-500, -1000), eps)
    }

    @Test
    fun collapsedFraction_staysWithinZeroToOne() {
        for (offset in listOf(500, 0, -1, -250, -500, -999, -1000, -1500, -10000)) {
            val f = CollapseMath.collapsedFraction(offset, 1000)
            assertTrue("offset=$offset gave $f", f in 0f..1f)
        }
    }

    @Test
    fun collapsedFraction_growsAsOffsetGetsMoreNegative() {
        var previous = -1f
        for (offset in listOf(100, 0, -100, -250, -500, -750, -1000, -1500)) {
            val f = CollapseMath.collapsedFraction(offset, 1000)
            assertTrue("fraction dropped at offset=$offset", f >= previous - eps)
            previous = f
        }
    }

    // blockAlpha

    @Test
    fun blockAlpha_atTop_isOne() {
        assertEquals(1f, CollapseMath.blockAlpha(0f), eps)
    }

    @Test
    fun blockAlpha_atThirtyPercent_isHalf() {
        assertEquals(0.5f, CollapseMath.blockAlpha(0.3f), eps)
    }

    @Test
    fun blockAlpha_atFadeOutPoint_isZero() {
        assertEquals(0f, CollapseMath.blockAlpha(0.6f), eps)
    }

    @Test
    fun blockAlpha_pastFadeOut_staysZero() {
        for (f in listOf(0.61f, 0.75f, 0.9f, 1f, 2f)) {
            assertEquals(0f, CollapseMath.blockAlpha(f), eps)
        }
    }

    @Test
    fun blockAlpha_negativeFraction_clampsToOne() {
        assertEquals(1f, CollapseMath.blockAlpha(-0.5f), eps)
    }

    @Test
    fun blockAlpha_neverIncreasesAndStaysWithinZeroToOne() {
        var previous = Float.POSITIVE_INFINITY
        var f = -0.5f
        while (f <= 2f) {
            val a = CollapseMath.blockAlpha(f)
            assertTrue("blockAlpha($f)=$a out of range", a in 0f..1f)
            assertTrue("blockAlpha rose at $f", a <= previous + eps)
            previous = a
            f += 0.05f
        }
    }

    // breadcrumbAlpha

    @Test
    fun breadcrumbAlpha_atTop_isOne() {
        assertEquals(1f, CollapseMath.breadcrumbAlpha(0f), eps)
    }

    @Test
    fun breadcrumbAlpha_atHalfwayToFadeOut_isHalf() {
        assertEquals(0.5f, CollapseMath.breadcrumbAlpha(0.225f), eps)
    }

    @Test
    fun breadcrumbAlpha_atFadeOutPoint_isZero() {
        assertEquals(0f, CollapseMath.breadcrumbAlpha(0.45f), eps)
    }

    @Test
    fun breadcrumbAlpha_pastFadeOut_staysZero() {
        for (f in listOf(0.46f, 0.6f, 0.9f, 1f)) {
            assertEquals(0f, CollapseMath.breadcrumbAlpha(f), eps)
        }
    }

    @Test
    fun breadcrumbAlpha_neverIncreasesAndStaysWithinZeroToOne() {
        var previous = Float.POSITIVE_INFINITY
        var f = -0.5f
        while (f <= 2f) {
            val a = CollapseMath.breadcrumbAlpha(f)
            assertTrue("breadcrumbAlpha($f)=$a out of range", a in 0f..1f)
            assertTrue("breadcrumbAlpha rose at $f", a <= previous + eps)
            previous = a
            f += 0.05f
        }
    }

    @Test
    fun breadcrumbs_fadeBeforeTitle() {
        // At 40% collapsed the breadcrumbs are nearly gone but the title is still partly visible.
        assertTrue(CollapseMath.breadcrumbAlpha(0.4f) < CollapseMath.blockAlpha(0.4f))
    }

    // combined

    @Test
    fun offsetToAlpha_pipeline() {
        val range = 1000
        assertEquals(1f, CollapseMath.blockAlpha(CollapseMath.collapsedFraction(0, range)), eps)
        assertEquals(0.5f, CollapseMath.blockAlpha(CollapseMath.collapsedFraction(-300, range)), eps)
        assertEquals(0f, CollapseMath.blockAlpha(CollapseMath.collapsedFraction(-1000, range)), eps)
        assertEquals(1f, CollapseMath.breadcrumbAlpha(CollapseMath.collapsedFraction(0, range)), eps)
        assertEquals(0f, CollapseMath.breadcrumbAlpha(CollapseMath.collapsedFraction(-1000, range)), eps)
    }
}
