/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import android.graphics.Canvas
import android.graphics.Rect
import android.view.MotionEvent
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import me.zhanghai.android.fastscroll.FastScroller
import me.zhanghai.android.fastscroll.Predicate

/**
 * Lets the fast scroller measure a category's list. The library's own helper assumes full rows of
 * one height, which the months break.
 */
internal class CategoryScrollHelper(
    private val list: RecyclerView,
    private val layoutManager: GridLayoutManager,
    private val months: CategoryMonths
) : FastScroller.ViewHelper {
    private val bounds = Rect()
    private var rows: SectionRows? = null
    private var rowsSections: ListSections? = null
    private var rowsItemCount = 0
    private var rowsSpanCount = 0
    private var cellHeight = 0

    override fun addOnPreDrawListener(listener: Runnable) {
        list.addItemDecoration(object : RecyclerView.ItemDecoration() {
            override fun onDraw(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
                listener.run()
            }
        })
    }

    override fun addOnScrollChangedListener(listener: Runnable) {
        list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                listener.run()
            }
        })
    }

    override fun addOnTouchEventListener(listener: Predicate<MotionEvent>) {
        list.addOnItemTouchListener(object : RecyclerView.SimpleOnItemTouchListener() {
            override fun onInterceptTouchEvent(view: RecyclerView, event: MotionEvent): Boolean =
                listener.test(event)

            override fun onTouchEvent(view: RecyclerView, event: MotionEvent) {
                listener.test(event)
            }
        })
    }

    override fun getScrollRange(): Int {
        val rows = measure() ?: return 0
        return list.paddingTop + rows.top(rows.rowCount, months.headerHeight, cellHeight) +
            list.paddingBottom
    }

    override fun getScrollOffset(): Int {
        val rows = measure() ?: return 0
        val child = list.getChildAt(0) ?: return 0
        val position = list.getChildAdapterPosition(child)
        if (position == RecyclerView.NO_POSITION) {
            return 0
        }
        list.getDecoratedBoundsWithMargins(child, bounds)
        return list.paddingTop + rows.top(rows.rowOf(position), months.headerHeight, cellHeight) -
            bounds.top
    }

    override fun scrollTo(offset: Int) {
        val rows = measure() ?: return
        list.stopScroll()
        val row = rows.rowAt(offset - list.paddingTop, months.headerHeight, cellHeight)
        layoutManager.scrollToPositionWithOffset(
            rows.firstPosition(row), rows.top(row, months.headerHeight, cellHeight) - offset
        )
    }

    override fun getPopupText(): CharSequence? {
        val itemCount = list.adapter?.itemCount ?: 0
        for (index in 0..<list.childCount) {
            val child = list.getChildAt(index)
            if (child.bottom > list.paddingTop) {
                return list.getChildAdapterPosition(child).takeIf { it in 0..<itemCount }
                    ?.let { months.popupText(it) }
            }
        }
        return null
    }

    private fun measure(): SectionRows? {
        val itemCount = list.adapter?.itemCount ?: 0
        if (itemCount == 0) {
            return null
        }
        val sections = months.sections
        val spanCount = layoutManager.spanCount
        if (rows == null || rowsSections !== sections || rowsItemCount != itemCount ||
            rowsSpanCount != spanCount) {
            rows = SectionRows(sections, itemCount, spanCount)
            rowsSections = sections
            rowsItemCount = itemCount
            rowsSpanCount = spanCount
        }
        var height = 0
        for (index in 0..<list.childCount) {
            val child = list.getChildAt(index)
            val position = list.getChildAdapterPosition(child)
            if (position !in 0..<itemCount) {
                continue
            }
            list.getDecoratedBoundsWithMargins(child, bounds)
            val hasHeader = sections != null && sections.indexInSection(position) < spanCount
            height = maxOf(height, bounds.height() - if (hasHeader) months.headerHeight else 0)
        }
        if (height > 0) {
            cellHeight = height
        }
        return rows.takeIf { cellHeight > 0 }
    }
}
