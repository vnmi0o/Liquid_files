/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class ListSectionsTest {
    private val timeZone = TimeZone.getTimeZone("GMT+3")

    private fun millis(year: Int, month: Int, day: Int, hour: Int = 12): Long =
        Calendar.getInstance(timeZone).apply {
            clear()
            set(year, month - 1, day, hour, 0)
        }.timeInMillis

    private fun starts(times: List<Long>): List<Int> {
        val sections = ListSections.byMonth(times.size, timeZone) { times[it] }
        return (0 until sections.size).map { sections.start(it) }
    }

    @Test
    fun everyMonthIsASection() {
        val times = listOf(
            millis(2026, 12, 31, 23), millis(2026, 12, 1, 0), millis(2026, 11, 30, 23),
            millis(2025, 11, 30), millis(2025, 11, 2)
        )

        assertEquals(listOf(0, 2, 3), starts(times))
        assertEquals(listOf(0, 2, 3), starts(times.reversed()))
        assertEquals(emptyList<Int>(), starts(emptyList()))
    }

    @Test
    fun filesFromBefore1970HaveAMonthToo() {
        assertEquals(listOf(0, 1), starts(listOf(0L, millis(1969, 5, 1))))
    }

    @Test
    fun positionsKnowTheirPlace() {
        val sections = ListSections(intArrayOf(0, 4), 6)

        assertEquals(3, sections.indexInSection(3))
        assertEquals(0, sections.indexInSection(4))
        assertTrue(sections.isLastInSection(3))
        assertFalse(sections.isLastInSection(4))
        assertTrue(sections.isLastInSection(5))
        assertFalse(6 in sections)
        assertFalse(-1 in sections)
    }

    @Test
    fun aSectionStartsANewRow() {
        // Four files, then one more; three columns.
        val rows = SectionRows(ListSections(intArrayOf(0, 4), 5), 5, 3)

        assertEquals(3, rows.rowCount)
        assertEquals(listOf(0, 3, 4), (0 until rows.rowCount).map { rows.firstPosition(it) })
        assertEquals(0, rows.rowOf(2))
        assertEquals(1, rows.rowOf(3))
        assertEquals(110, rows.top(1, 10, 100))
        assertEquals(210, rows.top(2, 10, 100))
        assertEquals(2 * 10 + 3 * 100, rows.top(rows.rowCount, 10, 100))
        assertEquals(0, rows.rowAt(-5, 10, 100))
        assertEquals(0, rows.rowAt(109, 10, 100))
        assertEquals(1, rows.rowAt(110, 10, 100))
        assertEquals(2, rows.rowAt(10_000, 10, 100))
    }

    @Test
    fun withoutSectionsRowsAreFull() {
        val rows = SectionRows(null, 7, 3)

        assertEquals(listOf(0, 3, 6), (0 until rows.rowCount).map { rows.firstPosition(it) })
        assertEquals(300, rows.top(rows.rowCount, 10, 100))
    }
}
