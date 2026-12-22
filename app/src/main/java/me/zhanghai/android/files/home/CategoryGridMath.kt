/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

object CategoryGridMath {
    /** How many cells of about [cellTarget] fit side by side in [available], at least [minimum]. */
    fun columns(available: Int, cellTarget: Int, minimum: Int): Int =
        if (cellTarget <= 0) minimum else (available / cellTarget).coerceAtLeast(minimum)

    /** The padding on each side that keeps content no wider than [maxWidth] and centred. */
    fun sideInset(width: Int, maxWidth: Int): Int = ((width - maxWidth) / 2).coerceAtLeast(0)
}

/** The rows of a grid in which a header takes a whole row of its own, for scrolling by pixels. */
class CategoryRows(itemCount: Int, spanCount: Int, isHeader: (Int) -> Boolean) {
    private val firstPositions: IntArray
    private val headersBefore: IntArray

    val rowCount: Int

    init {
        val firsts = IntArray(itemCount)
        val headers = IntArray(itemCount + 1)
        var rows = 0
        var headerRows = 0
        var column = spanCount
        for (position in 0 until itemCount) {
            val header = isHeader(position)
            if (header || column >= spanCount) {
                firsts[rows] = position
                headers[rows] = headerRows
                ++rows
                column = 0
            }
            if (header) {
                ++headerRows
                column = spanCount
            } else {
                ++column
            }
        }
        headers[rows] = headerRows
        rowCount = rows
        firstPositions = firsts.copyOf(rows)
        headersBefore = headers.copyOf(rows + 1)
    }

    fun firstPosition(row: Int): Int = firstPositions[row]

    fun rowOf(position: Int): Int {
        val index = firstPositions.binarySearch(position)
        return if (index >= 0) index else (-index - 2).coerceAtLeast(0)
    }

    /** The distance from the top of the content to [row]; [rowCount] gives the total height. */
    fun top(row: Int, headerHeight: Int, cellHeight: Int): Int =
        headersBefore[row] * headerHeight + (row - headersBefore[row]) * cellHeight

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
