/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.selection

/** What one finger move changes: adapter positions to select and to deselect. */
data class SelectionChange(val select: List<Int>, val deselect: List<Int>) {
    val isEmpty: Boolean
        get() = select.isEmpty() && deselect.isEmpty()
}

/**
 * The range of a drag selection, from the long-pressed [anchor] to the finger. Items that were
 * selected before the drag stay selected when the range shrinks back over them.
 */
class DragSelectRange(private val anchor: Int, private val selectedBefore: Set<Int>) {
    private var start = anchor
    private var end = anchor

    fun moveTo(position: Int): SelectionChange {
        val newStart = minOf(anchor, position)
        val newEnd = maxOf(anchor, position)
        val select = (newStart..newEnd).filter { it !in start..end && it !in selectedBefore }
        val deselect = (start..end).filter { it !in newStart..newEnd && it !in selectedBefore }
        start = newStart
        end = newEnd
        return SelectionChange(select, deselect)
    }
}
