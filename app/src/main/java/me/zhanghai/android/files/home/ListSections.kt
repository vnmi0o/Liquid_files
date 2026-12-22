/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import java.util.Calendar
import java.util.TimeZone

/** Runs of items under one header each. [starts] has the first position of every run. */
class ListSections(private val starts: IntArray, private val itemCount: Int) {
    val size: Int
        get() = starts.size

    fun start(section: Int): Int = starts[section]

    fun end(section: Int): Int = if (section + 1 < starts.size) starts[section + 1] else itemCount

    /** How many items of its section come before [position]. */
    fun indexInSection(position: Int): Int = position - start(sectionOf(position))

    fun isLastInSection(position: Int): Boolean = position + 1 == end(sectionOf(position))

    operator fun contains(position: Int): Boolean = starts.isNotEmpty() && position in 0..<itemCount

    private fun sectionOf(position: Int): Int {
        val index = starts.binarySearch(position)
        return if (index >= 0) index else -index - 2
    }

    companion object {
        /** A section for every month, for items that are sorted by time in either direction. */
        fun byMonth(
            itemCount: Int,
            timeZone: TimeZone = TimeZone.getDefault(),
            millisOf: (Int) -> Long
        ): ListSections {
            val calendar = Calendar.getInstance(timeZone)
            val starts = mutableListOf<Int>()
            var monthStart = 0L
            var monthEnd = 0L
            for (position in 0..<itemCount) {
                val millis = millisOf(position)
                if (position > 0 && millis in monthStart..<monthEnd) {
                    continue
                }
                starts += position
                calendar.timeInMillis = millis
                calendar.set(Calendar.DAY_OF_MONTH, 1)
                calendar.set(Calendar.HOUR_OF_DAY, 0)
                calendar.set(Calendar.MINUTE, 0)
                calendar.set(Calendar.SECOND, 0)
                calendar.set(Calendar.MILLISECOND, 0)
                monthStart = calendar.timeInMillis
                calendar.add(Calendar.MONTH, 1)
                monthEnd = calendar.timeInMillis
            }
            return ListSections(starts.toIntArray(), itemCount)
        }
    }
}

/** The rows of a grid whose sections each start a new row, for scrolling by pixels. */
class SectionRows(sections: ListSections?, itemCount: Int, spanCount: Int) {
    private val firstPositions: IntArray
    private val headersBefore: IntArray

    val rowCount: Int
        get() = firstPositions.size

    init {
        val firsts = mutableListOf<Int>()
        val headers = mutableListOf(0)
        if (sections == null) {
            for (position in 0..<itemCount step spanCount) {
                firsts += position
                headers += 0
            }
        } else {
            for (section in 0..<sections.size) {
                for (position in sections.start(section)..<sections.end(section) step spanCount) {
                    firsts += position
                    headers += section + 1
                }
            }
        }
        firstPositions = firsts.toIntArray()
        headersBefore = headers.toIntArray()
    }

    fun firstPosition(row: Int): Int = firstPositions[row]

    fun rowOf(position: Int): Int {
        val index = firstPositions.binarySearch(position)
        return if (index >= 0) index else (-index - 2).coerceAtLeast(0)
    }

    /** From the top of the content to [row] with its header; [rowCount] gives the total height. */
    fun top(row: Int, headerHeight: Int, cellHeight: Int): Int =
        headersBefore[row] * headerHeight + row * cellHeight

    /** The row covering [y], clamped to the existing rows. */
    fun rowAt(y: Int, headerHeight: Int, cellHeight: Int): Int {
        var low = 0
        var high = rowCount - 1
        while (low < high) {
            val middle = (low + high + 1) / 2
            if (top(middle, headerHeight, cellHeight) <= y) {
                low = middle
            } else {
                high = middle - 1
            }
        }
        return low
    }
}
