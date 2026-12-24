/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filetools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanMathTest {
    private val square = listOf(0.2f, 0.2f, 0.8f, 0.2f, 0.8f, 0.8f, 0.2f, 0.8f)

    @Test
    fun onlyConvexClockwiseShapesArePages() {
        assertTrue(ScanMath.isValid(square))
        assertTrue(ScanMath.isValid(ScanMath.WHOLE_PHOTO))
        assertTrue(ScanMath.isValid(ScanMath.DEFAULT_CORNERS))
        val crossed = listOf(0.8f, 0.2f, 0.2f, 0.2f, 0.8f, 0.8f, 0.2f, 0.8f)
        val dented = listOf(0.2f, 0.2f, 0.8f, 0.2f, 0.4f, 0.4f, 0.2f, 0.8f)
        val tiny = listOf(0.2f, 0.2f, 0.25f, 0.2f, 0.25f, 0.25f, 0.2f, 0.25f)
        assertFalse(ScanMath.isValid(crossed))
        assertFalse(ScanMath.isValid(dented))
        assertFalse(ScanMath.isValid(tiny))
    }

    @Test
    fun anyOrderBecomesClockwiseFromTheTopLeft() {
        val backwards = listOf(0.8f, 0.8f, 0.8f, 0.2f, 0.2f, 0.2f, 0.2f, 0.8f)
        assertEquals(square, ScanMath.fromTopLeft(backwards))
    }

    @Test
    fun fourTurnsAreNone() {
        val once = ScanMath.turnRight(square)
        // What was at the bottom left is now at the top left.
        assertEquals(square.subList(6, 8), once.subList(0, 2))
        assertTrue(ScanMath.isValid(once))
        assertEquals(square, (1..4).fold(square) { corners, _ -> ScanMath.turnRight(corners) })
    }

    @Test
    fun theResolutionOfThePhotoIsKept() {
        assertEquals(
            3000 to 4000, ScanMath.outputSize(ScanMath.WHOLE_PHOTO, 3000, 4000, null, 0)
        )
        assertEquals(
            1500 to 2000, ScanMath.outputSize(ScanMath.WHOLE_PHOTO, 3000, 4000, null, 2000)
        )
        assertEquals(
            4000 to 3000,
            ScanMath.outputSize(ScanMath.turnRight(ScanMath.WHOLE_PHOTO), 3000, 4000, null, 0)
        )
    }

    @Test
    fun almostPaperBecomesPaper() {
        val ratio = PageSize.A4.ratio
        val (width, height) = ScanMath.outputSize(ScanMath.WHOLE_PHOTO, 3000, 4000, ratio, 0)
        assertEquals(4000, height)
        assertEquals(ratio!!, height / width.toFloat(), 0.001f)
        assertEquals(
            1000 to 4000, ScanMath.outputSize(ScanMath.WHOLE_PHOTO, 1000, 4000, ratio, 0)
        )
    }

    @Test
    fun aTurnedWholePhotoIsStillWhole() {
        assertTrue(ScanMath.isWholePhoto(ScanMath.WHOLE_PHOTO))
        assertTrue(ScanMath.isWholePhoto(ScanMath.turnRight(ScanMath.WHOLE_PHOTO)))
        assertFalse(ScanMath.isWholePhoto(ScanMath.DEFAULT_CORNERS))
        assertFalse(ScanMath.isWholePhoto(emptyList()))
    }
}
