/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filejob

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class FileJobProgressTextTest {
    @Test
    fun percentRoundsDownAndStaysInRange() {
        assertEquals(0, FileJobProgressText.percent(0f))
        assertEquals(42, FileJobProgressText.percent(0.429f))
        assertEquals(57, FileJobProgressText.percent(57f / 100))
        assertEquals(99, FileJobProgressText.percent(0.999999f))
        assertEquals(100, FileJobProgressText.percent(1f))
        assertEquals(100, FileJobProgressText.percent(1.5f))
        assertEquals(0, FileJobProgressText.percent(-0.5f))
    }

    @Test
    fun detailStartsWithThePercentage() {
        fun detail(fraction: Float?, text: String?) =
            FileJobProgressText.detail(fraction, text, Locale.US)
        assertEquals("25% · 3 / 12", detail(0.25f, "3 / 12"))
        assertEquals("50%", detail(0.5f, null))
        assertEquals("3 / 12", detail(null, "3 / 12"))
        assertEquals("", detail(null, null))
    }
}
