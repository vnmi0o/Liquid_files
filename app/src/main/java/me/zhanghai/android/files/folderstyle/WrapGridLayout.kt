/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.folderstyle

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import androidx.core.view.children
import androidx.core.view.isGone
import me.zhanghai.android.files.util.dpToDimensionPixelSize
import kotlin.math.max

/**
 * Equal cells in as many columns as fit, up to [maxColumns]. Hidden children leave no gap, which
 * a GridLayout cannot do.
 */
class WrapGridLayout(context: Context, attrs: AttributeSet?) : ViewGroup(context, attrs) {
    var maxColumns = Int.MAX_VALUE

    private val cellSize = context.dpToDimensionPixelSize(CELL_DP)

    private var columns = 1

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        columns = max(1, width / cellSize).coerceAtMost(maxColumns)
        val childWidthSpec =
            MeasureSpec.makeMeasureSpec(width / columns, MeasureSpec.EXACTLY)
        val childHeightSpec = MeasureSpec.makeMeasureSpec(cellSize, MeasureSpec.EXACTLY)
        var count = 0
        for (child in children) {
            if (child.isGone) {
                continue
            }
            child.measure(childWidthSpec, childHeightSpec)
            ++count
        }
        val rows = (count + columns - 1) / columns
        setMeasuredDimension(width, max(rows * cellSize, suggestedMinimumHeight))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val width = r - l
        val cellWidth = width / columns
        val isRtl = layoutDirection == View.LAYOUT_DIRECTION_RTL
        var index = 0
        for (child in children) {
            if (child.isGone) {
                continue
            }
            val column = index % columns
            val left = if (isRtl) width - (column + 1) * cellWidth else column * cellWidth
            val top = index / columns * cellSize
            child.layout(left, top, left + cellWidth, top + cellSize)
            ++index
        }
    }

    private companion object {
        const val CELL_DP = 56
    }
}
