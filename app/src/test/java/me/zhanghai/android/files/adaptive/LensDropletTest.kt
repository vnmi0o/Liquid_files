/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LensDropletTest {
    private val width = 250f
    private val left = 12f
    private val right = left + 4 * width

    private fun LensDroplet.frame(seconds: Float = 1 / 120f) =
        step(seconds, width, left, right, MAX_SCALE_Y)

    /** Runs to rest and returns the time it took. */
    private fun LensDroplet.settle(seconds: Float = 1 / 120f, onFrame: () -> Unit = {}): Float {
        var time = 0f
        while (frame(seconds)) {
            onFrame()
            time += seconds
            assertTrue("still moving after $time s", time < 2f)
        }
        return time
    }

    @Test
    fun slideOvershootsALittleAndEndsExactlyOnTheTab() {
        for (seconds in listOf(1 / 120f, 1 / 60f)) {
            val lens = LensDroplet().apply { snapTo(left) }
            val target = left + 2 * width
            lens.slideTo(target)
            var farthest = 0f
            var widest = 1f
            val time = lens.settle(seconds) {
                farthest = maxOf(farthest, lens.x)
                widest = maxOf(widest, lens.scaleX)
            }
            val overshoot = (farthest - target) / (2 * width)
            assertTrue("overshoot $overshoot", overshoot in 0.01f..0.08f)
            assertTrue("stretch $widest", widest in 1.08f..1.26f)
            assertTrue("took $time s", time < 0.75f)
            assertEquals(target, lens.x, 0f)
            assertEquals(1f, lens.scaleX, 0f)
            assertEquals(1f, lens.scaleY, 0f)
        }
    }

    @Test
    fun visibleLensNeverLeavesTheBar() {
        val lens = LensDroplet().apply { snapTo(left + width) }
        lens.setPressed(true)
        fun check() {
            val half = width * lens.scaleX / 2
            val center = lens.x + width / 2
            assertTrue(center - half >= left - EPS)
            assertTrue(center + half <= right + EPS)
            assertTrue(lens.scaleY <= MAX_SCALE_Y)
        }
        lens.follow(right - width / 2)
        repeat(60) { lens.frame(); check() }
        lens.follow(left - width / 2)
        repeat(60) { lens.frame(); check() }
        lens.setPressed(false)
        lens.slideTo(right - width)
        lens.settle { check() }
        assertEquals(right - width, lens.x, 0f)
    }

    @Test
    fun retargetingMidFlightDoesNotJump() {
        val lens = LensDroplet().apply { snapTo(left) }
        lens.slideTo(left + 3 * width)
        repeat(12) { lens.frame() }
        val before = lens.x
        lens.slideTo(left)
        lens.frame()
        assertTrue(kotlin.math.abs(lens.x - before) < width * 0.35f)
        lens.settle()
        assertEquals(left, lens.x, 0f)
    }

    @Test
    fun heldLensStaysSwollenAndStopsMoving() {
        val lens = LensDroplet().apply { snapTo(left + width) }
        lens.setPressed(true)
        lens.settle()
        assertTrue(lens.scaleX > 1.05f)
        assertFalse(lens.frame())
        lens.setPressed(false)
        lens.settle()
        assertEquals(1f, lens.scaleX, 0f)
    }

    private companion object {
        const val MAX_SCALE_Y = 1.14f
        const val EPS = 0.01f
    }
}
