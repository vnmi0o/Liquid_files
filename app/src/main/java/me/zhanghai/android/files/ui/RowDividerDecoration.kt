/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import me.zhanghai.android.files.R

/** A hairline under every row except the last, starting where the row's text starts. */
class RowDividerDecoration(
    context: Context,
    private val enabled: () -> Boolean
) : RecyclerView.ItemDecoration() {
    private val density = context.resources.displayMetrics.density
    private val insetStart = INSET_START_DP * density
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
        val rtl = parent.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL
        for (i in 0 until parent.childCount) {
            val child = parent.getChildAt(i)
            val position = parent.getChildAdapterPosition(child)
            if (position == RecyclerView.NO_POSITION || position == count - 1) {
                continue
            }
            val y = child.bottom + child.translationY
            // Follows a row that the item animator fades in or out.
            paint.alpha = (baseAlpha * child.alpha).toInt()
            val start = if (rtl) 0f else insetStart
            val end = if (rtl) parent.width - insetStart else parent.width.toFloat()
            canvas.drawLine(start, y, end, y, paint)
        }
    }

    private companion object {
        const val INSET_START_DP = 72
    }
}
