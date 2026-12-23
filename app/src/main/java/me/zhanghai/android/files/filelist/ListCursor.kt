/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

enum class CursorMove {
    LEFT, RIGHT, UP, DOWN, HOME, END, PAGE_UP, PAGE_DOWN
}

/** Where the keyboard cursor goes in a list or grid, as in File Explorer. */
object ListCursor {
    /**
     * The position after [move] from [index]. [columnOf] is the column of a position, so a grid
     * may have short rows, as before a month header. Left and right only move in a grid.
     */
    fun move(
        index: Int,
        count: Int,
        move: CursorMove,
        columnOf: (Int) -> Int,
        isGrid: Boolean,
        isRtl: Boolean = false,
        pageRows: Int = 1
    ): Int {
        if (count <= 0) {
            return -1
        }
        val start = index.coerceIn(0, count - 1)
        return when (move) {
            CursorMove.LEFT, CursorMove.RIGHT -> {
                if (!isGrid) {
                    start
                } else {
                    val step = if ((move == CursorMove.RIGHT) != isRtl) 1 else -1
                    (start + step).coerceIn(0, count - 1)
                }
            }
            CursorMove.UP -> up(start, columnOf(start), columnOf)
            CursorMove.DOWN -> down(start, count, columnOf(start), columnOf)
            CursorMove.HOME -> 0
            CursorMove.END -> count - 1
            CursorMove.PAGE_UP, CursorMove.PAGE_DOWN -> {
                val column = columnOf(start)
                var position = start
                repeat(pageRows.coerceAtLeast(1)) {
                    position = if (move == CursorMove.PAGE_UP) {
                        up(position, column, columnOf)
                    } else {
                        down(position, count, column, columnOf)
                    }
                }
                position
            }
        }
    }

    /** The positions between the anchor of a selection and the cursor. */
    fun range(anchor: Int, cursor: Int): IntRange = minOf(anchor, cursor)..maxOf(anchor, cursor)

    private fun up(index: Int, column: Int, columnOf: (Int) -> Int): Int {
        val rowStart = rowStart(index, columnOf)
        if (rowStart == 0) {
            return index
        }
        val previousStart = rowStart(rowStart - 1, columnOf)
        return minOf(previousStart + column, rowStart - 1)
    }

    private fun down(index: Int, count: Int, column: Int, columnOf: (Int) -> Int): Int {
        val nextStart = rowEnd(index, count, columnOf) + 1
        if (nextStart >= count) {
            return index
        }
        return minOf(nextStart + column, rowEnd(nextStart, count, columnOf))
    }

    private fun rowStart(index: Int, columnOf: (Int) -> Int): Int {
        var start = index
        while (start > 0 && columnOf(start) != 0) {
            --start
        }
        return start
    }

    private fun rowEnd(index: Int, count: Int, columnOf: (Int) -> Int): Int {
        var end = index
        while (end + 1 < count && columnOf(end + 1) != 0) {
            ++end
        }
        return end
    }
}
