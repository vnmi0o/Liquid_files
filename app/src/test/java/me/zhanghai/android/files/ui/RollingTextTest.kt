/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RollingTextTest {
    private fun tokens(text: String) =
        RollingText.tokens(text).map { text.substring(it.start, it.end) }

    private fun match(old: String, new: String) = RollingText.match(tokens(old), tokens(new))

    @Test
    fun numbersKeepTheirSeparators() {
        assertEquals(
            listOf("1.2", "GB", "(", "1,234,567", "bytes)"), tokens("1.2 GB (1,234,567 bytes)")
        )
        assertEquals(listOf("5", "folders,", "3", "files"), tokens("5 folders, 3 files"))
        assertEquals(listOf("43", "%"), tokens("43%"))
        assertEquals(listOf("1\u202F234", "o"), tokens("1\u202F234\u00A0o"))
        assertEquals(listOf("3", "."), tokens("3."))
        assertEquals(emptyList<String>(), tokens(" "))
    }

    @Test
    fun wordsSplitWhereAsked() {
        assertEquals(2, RollingText.tokens("abcd") { it == 2 }.size)
    }

    @Test
    fun wordsStayAndNumbersFollow() {
        assertArrayEquals(intArrayOf(0, 1), match("3 selected", "12 selected"))
        assertArrayEquals(intArrayOf(0, -1, 2), match("1.2 GB free", "998 MB free"))
        assertArrayEquals(intArrayOf(2, 3), match("5 folders, 3 files", "3 files"))
        assertArrayEquals(intArrayOf(-1, -1, 0, 1), match("3 files", "5 folders, 3 files"))
        assertArrayEquals(intArrayOf(), match("3 files", ""))
    }

    @Test
    fun valuesPickTheDirection() {
        assertEquals(1234.0, RollingText.valueOf("1,234"), 1e-6)
        assertEquals(1.25, RollingText.valueOf("1.25"), 1e-6)
        assertEquals(43.0, RollingText.valueOf("43"), 1e-6)
        assertEquals(999.0, RollingText.valueOf("999"), 1e-6)
        assertTrue(RollingText.valueOf("\u0661\u0662") > RollingText.valueOf("9"))
    }
}
