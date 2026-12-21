/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import androidx.core.content.ContextCompat
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceGroupAdapter
import androidx.recyclerview.widget.RecyclerView
import me.zhanghai.android.files.R

/** Draws the rows between two category headers as one rounded, inset card. */
class GroupedCardDecoration(context: Context) : RecyclerView.ItemDecoration() {
    private val density = context.resources.displayMetrics.density
    private val inset = (16 * density).toInt()
    private val radius = 18 * density
    private val dividerInset = 16 * density
    private val gradient = LinearGradient(
        0f, 0f, 0f, 1f, ContextCompat.getColor(context, R.color.ios_card_top),
        ContextCompat.getColor(context, R.color.ios_card_bottom), Shader.TileMode.CLAMP
    )
    private val gradientMatrix = Matrix()
    private val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = gradient }
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density
        color = ContextCompat.getColor(context, R.color.ios_card_edge)
    }
    private val dividerPaint = Paint().apply {
        color = ContextCompat.getColor(context, R.color.ios_separator)
        strokeWidth = 0.5f * density
    }
    private val rect = RectF()

    override fun getItemOffsets(
        outRect: android.graphics.Rect, view: View, parent: RecyclerView, state: RecyclerView.State
    ) {
        outRect.left = inset
        outRect.right = inset
    }

    override fun onDraw(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        val adapter = parent.adapter as? PreferenceGroupAdapter ?: return
        val count = adapter.itemCount
        var runTop = 0f
        var runBottom = 0f
        var inRun = false
        var runStartsAbove = false

        fun flush(endsBelow: Boolean) {
            if (!inRun) return
            val top = if (runStartsAbove) -radius * 2 else runTop
            val bottom = if (endsBelow) parent.height + radius * 2 else runBottom
            rect.set(inset.toFloat(), top, (parent.width - inset).toFloat(), bottom)
            gradientMatrix.setScale(1f, rect.height())
            gradientMatrix.postTranslate(0f, rect.top)
            gradient.setLocalMatrix(gradientMatrix)
            canvas.drawRoundRect(rect, radius, radius, cardPaint)
            canvas.drawRoundRect(rect, radius, radius, edgePaint)
            inRun = false
        }

        for (i in 0 until parent.childCount) {
            val child = parent.getChildAt(i)
            val pos = parent.getChildAdapterPosition(child)
            if (pos == RecyclerView.NO_POSITION) continue
            val isHeader = adapter.getItem(pos) is PreferenceCategory
            if (isHeader) {
                flush(false)
                continue
            }
            if (!inRun) {
                inRun = true
                runTop = child.top.toFloat()
                runStartsAbove = i == 0 && pos > 0 && adapter.getItem(pos - 1) !is PreferenceCategory
            }
            runBottom = child.bottom.toFloat()
        }
        val last = parent.childCount - 1
        val lastPos = if (last >= 0) parent.getChildAdapterPosition(parent.getChildAt(last)) else -1
        flush(lastPos in 0 until count - 1)

        for (i in 0 until parent.childCount - 1) {
            val child = parent.getChildAt(i)
            val next = parent.getChildAt(i + 1)
            val pos = parent.getChildAdapterPosition(child)
            val nextPos = parent.getChildAdapterPosition(next)
            if (pos == RecyclerView.NO_POSITION || nextPos == RecyclerView.NO_POSITION) continue
            if (adapter.getItem(pos) is PreferenceCategory
                || adapter.getItem(nextPos) is PreferenceCategory) continue
            val y = child.bottom.toFloat()
            canvas.drawLine(inset + dividerInset, y, parent.width - inset.toFloat(), y, dividerPaint)
        }
    }
}
