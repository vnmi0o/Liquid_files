/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max

class DockMorphTest {
    private val left = 48f
    private val width = 984f
    private val centerY = 2000f
    private val radius = 96f
    private val targetX = left + radius

    private fun blobs(progress: Float, count: Int = 4) =
        DockMorph.blobs(progress, left, width, centerY, radius, targetX, count)

    @Test
    fun startIsExactlyThePill() {
        for (count in 1..5) {
            val blobs = blobs(0f, count)
            assertEquals(count, blobs.size)
            assertEquals(left, blobs.first().cx - blobs.first().halfWidth, EPS)
            assertEquals(left + width, blobs.last().cx + blobs.last().halfWidth, EPS)
            for (blob in blobs) {
                assertEquals(radius, blob.radius, EPS)
                assertEquals(centerY, blob.cy, EPS)
                assertTrue(blob.cx - blob.halfWidth >= left - EPS)
                assertTrue(blob.cx + blob.halfWidth <= left + width + EPS)
            }
            // Each blob's straight part reaches into the next one's, so the union has no notches.
            for (i in 0 until count - 1) {
                val a = blobs[i]
                val b = blobs[i + 1]
                assertTrue(a.cx + a.halfWidth - a.radius >= b.cx - b.halfWidth + b.radius - EPS)
            }
        }
    }

    @Test
    fun endIsExactlyTheCircle() {
        for (blob in blobs(1f)) {
            assertEquals(targetX, blob.cx, EPS)
            assertEquals(centerY, blob.cy, EPS)
            assertEquals(radius, blob.radius, EPS)
            assertEquals(radius, blob.halfWidth, EPS)
        }
    }

    @Test
    fun shapeMovesContinuously() {
        val step = 0.0005f
        var previous = blobs(-DockMorph.MAX_OVERSHOOT - 0.05f)
        var p = -DockMorph.MAX_OVERSHOOT - 0.05f + step
        while (p <= 1f + DockMorph.MAX_OVERSHOOT + 0.05f) {
            val current = blobs(p)
            for (i in current.indices) {
                val a = previous[i]
                val b = current[i]
                val delta = max(
                    max(abs(a.cx - b.cx), abs(a.cy - b.cy)),
                    max(abs(a.halfWidth - b.halfWidth), abs(a.radius - b.radius))
                )
                assertTrue("jump of $delta at progress $p", delta < radius * 0.02f)
                assertTrue(b.halfWidth >= b.radius - EPS)
                assertTrue(b.radius > 0f)
            }
            previous = current
            p += step
        }
    }

    @Test
    fun selectedIconEndsInTheCircleAndOthersFade() {
        val blob = blobs(1f)[2]
        val selected = DockMorph.icon(1f, 2, 4, 2, blob, radius, 700f, 1990f, 72f, 72f)
        assertEquals(targetX, selected.x, EPS)
        assertEquals(centerY, selected.y, EPS)
        assertEquals(1f, selected.alpha, EPS)
        val other = DockMorph.icon(1f, 1, 4, 2, blobs(1f)[1], radius, 400f, 1990f, 72f, 72f)
        assertEquals(0f, other.alpha, EPS)
    }

    @Test
    fun iconsStartWhereTheBarDrawsThem() {
        val icon = DockMorph.icon(0f, 3, 4, 0, blobs(0f)[3], radius, 900f, 1980f, 60f, 72f)
        assertEquals(900f, icon.x, EPS)
        assertEquals(1980f, icon.y, EPS)
        assertEquals(60f, icon.size, EPS)
        assertEquals(1f, icon.alpha, EPS)
    }

    @Test
    fun travelStartsAndEndsOnTheMarkAndOvershootsBetween() {
        assertEquals(1f, DockMorph.travel(1f, 0f, 0f, 0.1f), EPS)
        assertEquals(0f, DockMorph.travel(1f, 0f, 1f, 0.1f), EPS)
        var lowest = 1f
        var t = 0f
        while (t <= 1f) {
            lowest = minOf(lowest, DockMorph.travel(1f, 0f, t, 0.1f))
            t += 0.01f
        }
        assertTrue(lowest < -0.05f)
    }

    @Test
    fun travelIsSettledBeforeTheGlassTakesOver() {
        var t = DockMorph.SETTLED
        while (t <= 1f) {
            assertEquals(0f, DockMorph.travel(1f, 0f, t, 0.1f), 1e-4f)
            assertEquals(1f, DockMorph.travel(0.3f, 1f, t, 0.06f), 1e-4f)
            t += 0.01f
        }
    }

    @Test
    fun neckOnlyBetweenNearbyBlobs() {
        val out = FloatArray(16)
        val a = DockMorph.Blob(100f, 0f, 50f, 50f)
        assertTrue(DockMorph.neck(a, DockMorph.Blob(240f, 0f, 50f, 50f), out))
        assertFalse(DockMorph.neck(a, DockMorph.Blob(1000f, 0f, 50f, 50f), out))
        // Deep inside each other: the union is already solid.
        assertFalse(DockMorph.neck(a, DockMorph.Blob(100f, 0f, 50f, 50f), out))
        for (value in out) {
            assertFalse(value.isNaN())
        }
    }

    @Test
    fun searchDropHidesInTheOpenPillAndRestsBesideTheCircle() {
        val endX = targetX + 2.3f * radius
        val hidden = DockMorph.searchBlob(0f, endX, centerY, radius)
        assertTrue(hidden.radius < radius)
        assertTrue(hidden.cx - hidden.radius > left && hidden.cx + hidden.radius < left + width)
        assertEquals(0f, DockMorph.searchIconAlpha(0f), EPS)
        val rest = DockMorph.searchBlob(1f, endX, centerY, radius)
        assertEquals(endX, rest.cx, EPS)
        assertEquals(radius, rest.radius, EPS)
        assertEquals(1f, DockMorph.searchIconAlpha(1f), EPS)
    }

    @Test
    fun threadToTheSearchDropIsGoneAtRest() {
        val out = FloatArray(16)
        val circle = blobs(1f).last()
        val search = DockMorph.searchBlob(1f, targetX + 2.3f * radius, centerY, radius)
        assertTrue(DockMorph.neck(circle, search, out, DockMorph.searchTether(0.9f)))
        assertFalse(DockMorph.neck(circle, search, out, DockMorph.searchTether(1f)))
    }

    private companion object {
        const val EPS = 0.01f
    }
}
