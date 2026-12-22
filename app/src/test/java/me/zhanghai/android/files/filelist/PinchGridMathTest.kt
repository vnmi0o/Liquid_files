/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PinchGridMathTest {
    @Test
    fun stepsPastTheMidpointAndStaysInRange() {
        assertEquals(5, PinchGridMath.step(5, 4.5f, 3..8))
        assertEquals(4, PinchGridMath.step(5, 4.35f, 3..8))
        assertEquals(4, PinchGridMath.step(4, 4.5f, 3..8))
        assertEquals(3, PinchGridMath.step(5, 0.5f, 3..8))
        assertEquals(8, PinchGridMath.step(5, 40f, 3..8))
    }

    @Test
    fun scaleFollowsTheFingersWithinLimits() {
        assertEquals(1f, PinchGridMath.scale(4, 4f), 0.001f)
        assertTrue(PinchGridMath.scale(4, 3.5f) > 1f)
        assertTrue(PinchGridMath.scale(4, 4.5f) < 1f)
        assertTrue(PinchGridMath.scale(2, 0.1f) < 1.15f)
    }

    @Test
    fun aPinchedSizeIsRememberedExactly() {
        for (width in listOf(366, 640, 876, 1080)) {
            for (columns in 2..9) {
                val zoom = FileGridMath.zoom(width, 1.3f, columns)
                assertEquals(columns, FileGridMath.columns(width, 1.3f, zoom))
            }
        }
    }

    @Test
    fun theDefaultIsAlwaysInRange() {
        for (width in 200..1400 step 20) {
            for (fontScale in listOf(1f, 1.3f, 2f)) {
                val range = FileGridMath.columnRange(width, fontScale, 130f)
                assertTrue(FileGridMath.columns(width, fontScale) in range)
            }
        }
    }
}
