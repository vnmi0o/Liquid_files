/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.widget.Checkable
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import me.zhanghai.android.files.R

/**
 * A hairline under every row except the last, starting where the row's text starts. Selected rows
 * have a rounded background instead, which a line would cut off.
 */
class RowDividerDecoration(
    context: Context,
    private val enabled: () -> Boolean
) : RecyclerView.ItemDecoration() {
    private val density = context.resources.displayMetrics.density
    private val insetEnd = context.resources.getDimension(R.dimen.lf_file_row_divider_end)
    private val paint = Paint().apply {
        color = ContextCompat.getColor(context, R.color.ios_separator)
        strokeWidth = maxOf(1f, 0.5f * density)
    }
    private val baseAlpha = paint.alpha

    override fun onDraw(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        if (!enabled()) {
            return
        }
        val count = parent.adapter?.itemCount ?: return
        val rtl = parent.layoutDirection == View.LAYOUT_DIRECTION_RTL
        for (i in 0 until parent.childCount) {
            val child = parent.getChildAt(i)
            val position = parent.getChildAdapterPosition(child)
            if (position == RecyclerView.NO_POSITION || position == count - 1) {
                continue
            }
            if (isHighlighted(child) || parent.findViewHolderForAdapterPosition(position + 1)
                    ?.let { isHighlighted(it.itemView) } == true) {
                continue
            }
            val textColumn = child.findViewById<View>(R.id.nameText)?.parent as? View ?: continue
            val y = child.bottom + child.translationY
            // Follows a row that the item animator fades in or out.
            paint.alpha = (baseAlpha * child.alpha).toInt()
            val start = if (rtl) insetEnd else child.left + textColumn.left.toFloat()
            val end = if (rtl) {
                child.left + textColumn.right.toFloat()
            } else {
                parent.width - insetEnd
            }
            canvas.drawLine(start, y, end, y, paint)
        }
    }

    private fun isHighlighted(row: View): Boolean =
        row.isActivated || (row as? Checkable)?.isChecked == true
}
