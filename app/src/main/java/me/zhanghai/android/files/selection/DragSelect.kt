/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.selection

import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout

/**
 * Selects rows by dragging from a long press, and scrolls the list while the finger rests near
 * the top or bottom edge. Works for the list and the grid, which share adapter order.
 */
class DragSelect(
    private val list: RecyclerView,
    private val refresh: SwipeRefreshLayout,
    private val isSelected: (Int) -> Boolean,
    private val apply: (SelectionChange) -> Unit
) : RecyclerView.SimpleOnItemTouchListener() {
    private var range: DragSelectRange? = null

    val isActive: Boolean
        get() = range != null

    private var x = 0f
    private var y = 0f
    private var moved = false
    private var isTouched = false
    private var downX = 0f
    private var downY = 0f
    private var refreshWasEnabled = true
    private val density = list.resources.displayMetrics.density
    private val consumed = IntArray(2)

    private val autoScroll = object : Runnable {
        override fun run() {
            if (range == null) {
                return
            }
            val step = scrollStep()
            if (step != 0) {
                scroll(step)
                select()
            }
            list.postOnAnimation(this)
        }
    }

    init {
        list.addOnItemTouchListener(this)
        list.adapter?.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
            override fun onChanged() {
                stop()
            }

            override fun onItemRangeInserted(positionStart: Int, itemCount: Int) {
                stop()
            }

            override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) {
                stop()
            }

            override fun onItemRangeMoved(fromPosition: Int, toPosition: Int, itemCount: Int) {
                stop()
            }
        })
    }

    /** Called from the long press on the row at [position], with the finger still down. */
    fun start(position: Int) {
        // A long press by TalkBack or a keyboard has no finger that could drag.
        if (!isTouched) {
            return
        }
        val adapter = list.adapter ?: return
        if (position !in 0 until adapter.itemCount) {
            return
        }
        stop()
        val before = (0 until adapter.itemCount).filterTo(HashSet()) { isSelected(it) }
        before.add(position)
        range = DragSelectRange(position, before)
        moved = false
        x = downX
        y = downY
        refreshWasEnabled = refresh.isEnabled
        refresh.isEnabled = false
        list.parent?.requestDisallowInterceptTouchEvent(true)
    }

    private fun stop() {
        if (range == null) {
            return
        }
        range = null
        list.removeCallbacks(autoScroll)
        refresh.isEnabled = refreshWasEnabled
    }

    override fun onInterceptTouchEvent(rv: RecyclerView, event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                stop()
                isTouched = true
                downX = event.x
                downY = event.y
            }
            // The row under the finger keeps the gesture until it actually moves.
            MotionEvent.ACTION_MOVE -> if (range != null) {
                track(event)
                return moved
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isTouched = false
                stop()
            }
        }
        return false
    }

    override fun onTouchEvent(rv: RecyclerView, event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> track(event)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isTouched = false
                stop()
            }
        }
    }

    /** Scrolls like a finger does, so the large title folds away before the rows move under it. */
    private fun scroll(step: Int) {
        list.startNestedScroll(ViewCompat.SCROLL_AXIS_VERTICAL, ViewCompat.TYPE_TOUCH)
        consumed.fill(0)
        list.dispatchNestedPreScroll(0, step, consumed, null, ViewCompat.TYPE_TOUCH)
        val rest = step - consumed[1]
        if (list.canScrollVertically(step)) {
            list.scrollBy(0, rest)
        } else if (rest < 0) {
            // At the top of the list the title unfolds; the rows must not be pulled down.
            list.dispatchNestedScroll(0, 0, 0, rest, null, ViewCompat.TYPE_TOUCH)
        }
    }

    private fun track(event: MotionEvent) {
        x = event.x
        y = event.y
        if (!moved) {
            val slop = SLOP_DP * density
            moved = kotlin.math.abs(x - downX) > slop || kotlin.math.abs(y - downY) > slop
            if (moved) {
                list.postOnAnimation(autoScroll)
            }
        }
        if (moved) {
            select()
        }
    }

    private fun select() {
        val range = range ?: return
        val position = positionAt(x, y) ?: return
        val change = range.moveTo(position)
        if (change.isEmpty) {
            return
        }
        list.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        apply(change)
    }

    /** The row under the finger; above or below all rows it is the first or last one showing. */
    private fun positionAt(x: Float, y: Float): Int? {
        list.findChildViewUnder(x, y)?.let { return positionOf(it) }
        var above: View? = null
        var below: View? = null
        for (index in 0 until list.childCount) {
            val child = list.getChildAt(index)
            if (above == null || child.top < above.top) {
                above = child
            }
            if (below == null || child.bottom > below.bottom) {
                below = child
            }
        }
        return when {
            above != null && y < above.top -> positionOf(above)
            below != null && y > below.bottom -> positionOf(below)
            else -> null
        }
    }

    private fun positionOf(child: View): Int? =
        list.getChildAdapterPosition(child).takeIf { it != RecyclerView.NO_POSITION }

    /** Pixels to scroll this frame: faster the deeper the finger is in an edge zone. */
    private fun scrollStep(): Int {
        if (!moved) {
            return 0
        }
        val zone = EDGE_DP * density
        val top = list.paddingTop + zone
        val bottom = list.height - list.paddingBottom - zone
        val depth = when {
            y < top -> -((top - y) / zone).coerceAtMost(1f)
            y > bottom -> ((y - bottom) / zone).coerceAtMost(1f)
            else -> return 0
        }
        return (depth * MAX_STEP_DP * density).toInt()
    }

    private companion object {
        const val SLOP_DP = 8
        const val EDGE_DP = 72
        const val MAX_STEP_DP = 12
    }
}
