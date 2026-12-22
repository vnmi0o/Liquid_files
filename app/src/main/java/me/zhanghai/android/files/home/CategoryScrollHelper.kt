/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import android.graphics.Canvas
import android.graphics.Rect
import android.view.MotionEvent
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import me.zhanghai.android.fastscroll.FastScroller
import me.zhanghai.android.fastscroll.Predicate

/**
 * Lets the fast scroller measure a category list. The library's own helper assumes rows of one
 * height, which month headers break.
 */
internal class CategoryScrollHelper(
    private val list: RecyclerView,
    private val adapter: CategoryFilesAdapter,
    private val onScrollTo: (atTop: Boolean) -> Unit
) : FastScroller.ViewHelper {
    private val bounds = Rect()
    private var rows: CategoryRows? = null
    private var rowsItems: List<CategoryItem>? = null
    private var rowsSpanCount = 0
    private var headerHeight = 0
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
        return list.paddingTop + rows.top(rows.rowCount, headerHeight, cellHeight) +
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
        return list.paddingTop + rows.top(rows.rowOf(position), headerHeight, cellHeight) -
            bounds.top
    }

    override fun scrollTo(offset: Int) {
        val rows = measure() ?: return
        val layoutManager = list.layoutManager as? LinearLayoutManager ?: return
        list.stopScroll()
        onScrollTo(offset <= 0)
        val row = rows.rowAt(offset - list.paddingTop, headerHeight, cellHeight)
        layoutManager.scrollToPositionWithOffset(
            rows.firstPosition(row), rows.top(row, headerHeight, cellHeight) - offset
        )
    }

    override fun getPopupText(): CharSequence? {
        for (index in 0 until list.childCount) {
            val child = list.getChildAt(index)
            if (child.bottom > list.paddingTop) {
                return adapter.popupLabel(list.context, list.getChildAdapterPosition(child))
            }
        }
        return null
    }

    private fun measure(): CategoryRows? {
        val items = adapter.currentList
        if (items.isEmpty()) {
            return null
        }
        val spanCount = (list.layoutManager as? GridLayoutManager)?.spanCount ?: 1
        if (rowsItems !== items || rowsSpanCount != spanCount) {
            rows = CategoryRows(items.size, spanCount) { items[it] is CategoryItem.Month }
            rowsItems = items
            rowsSpanCount = spanCount
        }
        for (index in 0 until list.childCount) {
            val child = list.getChildAt(index)
            val position = list.getChildAdapterPosition(child)
            if (position == RecyclerView.NO_POSITION || position >= items.size) {
                continue
            }
            list.getDecoratedBoundsWithMargins(child, bounds)
            if (items[position] is CategoryItem.Month) {
                headerHeight = bounds.height()
            } else {
                cellHeight = bounds.height()
            }
        }
        return rows.takeIf { cellHeight > 0 }
    }
}
