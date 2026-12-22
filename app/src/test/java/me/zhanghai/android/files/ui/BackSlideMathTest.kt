/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import androidx.activity.BackEventCompat.Companion.EDGE_LEFT
import androidx.activity.BackEventCompat.Companion.EDGE_NONE
import androidx.activity.BackEventCompat.Companion.EDGE_RIGHT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackSlideMathTest {
    private fun offset(progress: Float, startX: Float, touchX: Float, edge: Int = EDGE_LEFT) =
        BackSlideMath.offset(
            progress, startX, touchX, edge, BackSlideMath.direction(edge, false), 1000
        )

    @Test
    fun pageLeavesAwayFromTheSwipedEdge() {
        for (isRtl in listOf(false, true)) {
            assertEquals(1, BackSlideMath.direction(EDGE_LEFT, isRtl))
            assertEquals(-1, BackSlideMath.direction(EDGE_RIGHT, isRtl))
        }
        assertEquals(1, BackSlideMath.direction(EDGE_NONE, false))
        assertEquals(-1, BackSlideMath.direction(EDGE_NONE, true))
    }

    @Test
    fun pageStaysUnderTheFingerWhenProgressRunsAhead() {
        assertEquals(290f, offset(0.5f, 10f, 300f), 0.01f)
        assertEquals(300f, offset(0.5f, 990f, 690f, EDGE_RIGHT), 0.01f)
    }

    @Test
    fun pageGoesBackWithProgressAfterRelease() {
        val offsets = listOf(0.5f, 0.3f, 0.2f, 0.1f, 0f).map { offset(it, 0f, 300f) }
        assertEquals(listOf(300f, 300f, 200f, 100f, 0f), offsets.map { Math.round(it).toFloat() })
    }

    @Test
    fun pageNeverMovesPastItsEdges() {
        assertEquals(0f, offset(0.2f, 100f, 40f), 0f)
        assertEquals(1000f, offset(1.4f, 0f, 5000f), 0f)
    }

    @Test
    fun missingTouchPositionFallsBackToProgress() {
        assertEquals(400f, offset(0.4f, Float.NaN, Float.NaN), 0.01f)
    }

    @Test
    fun heldBackButtonOnlyPeeks() {
        assertEquals(250f, offset(1f, 0f, 0f, EDGE_NONE), 0.01f)
    }

    @Test
    fun pageBehindArrivesWithTheSwipe() {
        assertEquals(-300f, BackSlideMath.behindOffset(0f, 1000), 0.01f)
        assertEquals(-150f, BackSlideMath.behindOffset(500f, 1000), 0.01f)
        assertEquals(0f, BackSlideMath.behindOffset(1000f, 1000), 0f)
        // The gap the page in front leaves is always covered.
        for (offset in 0..1000 step 50) {
            assertTrue(1000 + BackSlideMath.behindOffset(offset.toFloat(), 1000) >= offset)
        }
    }

    @Test
    fun dimFadesOut() {
        assertTrue(BackSlideMath.dim(0f, 1000) > BackSlideMath.dim(500f, 1000))
        assertEquals(0f, BackSlideMath.dim(1000f, 1000), 0f)
        assertEquals(0f, BackSlideMath.dim(0f, 0), 0f)
    }

    @Test
    fun longerWayTakesLonger() {
        assertEquals(350L, BackSlideMath.settleMillis(0f, 1000f, 1000))
        assertEquals(265L, BackSlideMath.settleMillis(500f, 1000f, 1000))
        assertEquals(180L, BackSlideMath.settleMillis(0f, 0f, 1000))
        assertEquals(180L, BackSlideMath.settleMillis(0f, 0f, 0))
    }
}
