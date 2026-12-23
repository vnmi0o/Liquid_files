/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TypeAheadTest {
    private val names = listOf("Alarms", "Music", "Movies", "My notes.txt", "Pictures")

    private fun TypeAhead.press(text: String, now: Long, current: Int): Int =
        type(text, now, current, names.size) { names[it] }

    @Test
    fun lettersTypedQuicklyMakeUpAName() {
        val typeAhead = TypeAhead(1000)
        assertEquals(1, typeAhead.press("m", 0, 0))
        assertEquals(2, typeAhead.press("o", 100, 1))
        assertEquals(2, typeAhead.press("v", 200, 2))
    }

    @Test
    fun oneLetterAgainMovesOn() {
        val typeAhead = TypeAhead(1000)
        assertEquals(1, typeAhead.press("m", 0, -1))
        assertEquals(2, typeAhead.press("m", 100, 1))
        assertEquals(3, typeAhead.press("m", 200, 2))
        assertEquals(1, typeAhead.press("m", 300, 3))
    }

    @Test
    fun aPauseStartsOver() {
        val typeAhead = TypeAhead(1000)
        assertEquals(1, typeAhead.press("m", 0, 0))
        assertTrue(typeAhead.isActive(1000))
        assertFalse(typeAhead.isActive(1001))
        assertEquals(4, typeAhead.press("p", 2000, 1))
    }

    @Test
    fun spaceIsPartOfTheName() {
        val typeAhead = TypeAhead(1000)
        typeAhead.press("m", 0, 0)
        typeAhead.press("y", 100, 1)
        assertEquals(3, typeAhead.press(" ", 200, 3))
    }

    @Test
    fun nothingMatches() {
        val typeAhead = TypeAhead(1000)
        assertEquals(-1, typeAhead.press("z", 0, 0))
        typeAhead.reset()
        assertFalse(typeAhead.isActive(0))
    }
}
