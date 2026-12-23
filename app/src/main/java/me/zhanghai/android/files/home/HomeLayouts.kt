/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import me.zhanghai.android.files.R
import kotlin.math.max
import kotlin.math.min

/**
 * Home on wide windows: the storage column, the largest items and the recent files, side by side
 * as far as the measured width allows. Window size qualifiers cannot do this, because hiding the
 * sidebar changes the width but not the window.
 */
class HomeColumnsLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : ViewGroup(context, attrs) {
    private val density = resources.displayMetrics.density
    private val gap = (GAP_DP * density).toInt()
    private val columnHeights = IntArray(MAX_COLUMNS)
    private var lefts = IntArray(0)
    private var tops = IntArray(0)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val textScale = resources.configuration.fontScale.coerceIn(1f, 1.5f)
        val columns = when {
            width >= THREE_COLUMNS_DP * textScale * density -> 3
            width >= TWO_COLUMNS_DP * textScale * density -> 2
            else -> 1
        }
        showShortcuts(width)
        val side = if (columns == 1) {
            width
        } else {
            ((width - (columns - 1) * gap) / (columns - 1 + MAIN_WEIGHT)).toInt()
        }
        val main = width - (columns - 1) * (side + gap)
        if (lefts.size != childCount) {
            lefts = IntArray(childCount)
            tops = IntArray(childCount)
        }
        columnHeights.fill(0)
        for (index in 0 until childCount) {
            val child = getChildAt(index)
            val column = min(index, columns - 1)
            child.measure(
                MeasureSpec.makeMeasureSpec(if (column == 0) main else side, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
            )
            val top = columnHeights[column] + if (columnHeights[column] > 0) gap else 0
            lefts[index] = if (column == 0) 0 else main + gap + (column - 1) * (side + gap)
            tops[index] = top
            columnHeights[column] = top + child.measuredHeight
        }
        setMeasuredDimension(width, columnHeights.max())
    }

    /** Favorites and pinned folders are only listed here while the sidebar does not show them. */
    private fun showShortcuts(width: Int) {
        val shortcuts = findViewById<CollapsibleLayout>(R.id.homeShortcutsSection) ?: return
        val window = resources.configuration.screenWidthDp * density
        val isCollapsed = width < window - SIDEBAR_SLACK_DP * density
        if (shortcuts.isCollapsed != isCollapsed) {
            shortcuts.isCollapsed = isCollapsed
            // Cached measurements of the views in between must not answer for it.
            var view: View = shortcuts
            while (view !== this) {
                view.forceLayout()
                view = view.parent as View
            }
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val isRtl = layoutDirection == LAYOUT_DIRECTION_RTL
        for (index in 0 until childCount) {
            val child = getChildAt(index)
            val x = if (isRtl) right - left - lefts[index] - child.measuredWidth else lefts[index]
            child.layout(
                x, tops[index], x + child.measuredWidth, tops[index] + child.measuredHeight
            )
        }
    }

    private companion object {
        const val MAX_COLUMNS = 3
        const val GAP_DP = 20
        const val TWO_COLUMNS_DP = 760
        const val THREE_COLUMNS_DP = 1200
        const val MAIN_WEIGHT = 1.4f

        // More than a screen edge margin on each side, less than the narrowest sidebar.
        const val SIDEBAR_SLACK_DP = 200
    }
}

/** Equally wide tiles, as many in a row as fit; the tiles of a row are equally tall. */
class TileGridLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : ViewGroup(context, attrs) {
    var minCellWidthDp = 112f

    var maxColumns = 4

    /**
     * The last row's tiles widen so that it has no hole; there are then 2 or 4 columns. Set this
     * and the others before the first layout.
     */
    var fillsLastRow = true

    private var columns = 1

    override fun generateLayoutParams(attrs: AttributeSet?): LayoutParams =
        MarginLayoutParams(context, attrs)

    override fun generateLayoutParams(params: LayoutParams): LayoutParams =
        MarginLayoutParams(params)

    override fun generateDefaultLayoutParams(): LayoutParams =
        MarginLayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)

    override fun checkLayoutParams(params: LayoutParams?): Boolean = params is MarginLayoutParams

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val textScale = resources.configuration.fontScale.coerceAtLeast(1f)
        val fit =
            (width / (minCellWidthDp * textScale * resources.displayMetrics.density)).toInt()
        columns = if (fillsLastRow) {
            if (fit >= 4) 4 else 2
        } else {
            fit.coerceIn(1, maxColumns)
        }
        var height = 0
        var start = 0
        while (start < childCount) {
            val end = min(start + columns, childCount)
            val cells = if (fillsLastRow) end - start else columns
            var rowHeight = 0
            for (index in start until end) {
                val child = getChildAt(index)
                val params = child.layoutParams as MarginLayoutParams
                val cell = cellEdge(index - start + 1, cells, width) -
                    cellEdge(index - start, cells, width)
                val childWidth = max(0, cell - params.leftMargin - params.rightMargin)
                child.measure(
                    MeasureSpec.makeMeasureSpec(childWidth, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
                )
                rowHeight = max(
                    rowHeight, child.measuredHeight + params.topMargin + params.bottomMargin
                )
            }
            for (index in start until end) {
                val child = getChildAt(index)
                val params = child.layoutParams as MarginLayoutParams
                val childHeight = rowHeight - params.topMargin - params.bottomMargin
                if (child.measuredHeight != childHeight) {
                    child.measure(
                        MeasureSpec.makeMeasureSpec(child.measuredWidth, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(childHeight, MeasureSpec.EXACTLY)
                    )
                }
            }
            height += rowHeight
            start = end
        }
        setMeasuredDimension(width, height)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val width = right - left
        val isRtl = layoutDirection == LAYOUT_DIRECTION_RTL
        var y = 0
        var start = 0
        while (start < childCount) {
            val end = min(start + columns, childCount)
            val cells = if (fillsLastRow) end - start else columns
            var rowHeight = 0
            for (index in start until end) {
                val child = getChildAt(index)
                val params = child.layoutParams as MarginLayoutParams
                var x = cellEdge(index - start, cells, width) + params.leftMargin
                if (isRtl) {
                    x = width - x - child.measuredWidth
                }
                val childTop = y + params.topMargin
                child.layout(x, childTop, x + child.measuredWidth, childTop + child.measuredHeight)
                rowHeight = max(
                    rowHeight, child.measuredHeight + params.topMargin + params.bottomMargin
                )
            }
            y += rowHeight
            start = end
        }
    }

    private fun cellEdge(cell: Int, cells: Int, width: Int): Int = cell * width / cells
}

/** A section that can take no room. It is set while measuring, so it asks for no layout. */
class CollapsibleLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {
    var isCollapsed = false
        set(value) {
            field = value
            importantForAccessibility = if (value) {
                IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            } else {
                IMPORTANT_FOR_ACCESSIBILITY_AUTO
            }
            descendantFocusability =
                if (value) FOCUS_BLOCK_DESCENDANTS else FOCUS_AFTER_DESCENDANTS
        }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (isCollapsed) {
            setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), 0)
        } else {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        if (isCollapsed) {
            for (index in 0 until childCount) {
                getChildAt(index).layout(0, 0, 0, 0)
            }
        } else {
            super.onLayout(changed, left, top, right, bottom)
        }
    }
}
