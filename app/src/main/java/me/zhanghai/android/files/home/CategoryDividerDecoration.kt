/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import me.zhanghai.android.files.R

/**
 * The Files list's hairline, kept inside each row so that it stays with a centred column on wide
 * windows. Rows without a recentName, such as a header, get none.
 */
internal class CategoryDividerDecoration(context: Context) : RecyclerView.ItemDecoration() {
    private val paint = Paint().apply {
        color = ContextCompat.getColor(context, R.color.ios_separator)
        strokeWidth = maxOf(1f, 0.5f * context.resources.displayMetrics.density)
    }
    private val baseAlpha = paint.alpha

    override fun onDraw(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        val count = parent.adapter?.itemCount ?: return
        val rtl = parent.layoutDirection == View.LAYOUT_DIRECTION_RTL
        for (index in 0 until parent.childCount) {
            val child = parent.getChildAt(index)
            val position = parent.getChildAdapterPosition(child)
            if (position == RecyclerView.NO_POSITION || position == count - 1) {
                continue
            }
            val textColumn = child.findViewById<View>(R.id.recentName)?.parent as? View ?: continue
            val start = child.left + if (rtl) 0 else textColumn.left
            val end = if (rtl) child.left + textColumn.right else child.right
            val y = child.bottom + child.translationY
            // Follows a row that the item animator fades in or out.
            paint.alpha = (baseAlpha * child.alpha).toInt()
            canvas.drawLine(start.toFloat(), y, end.toFloat(), y, paint)
        }
    }
}
