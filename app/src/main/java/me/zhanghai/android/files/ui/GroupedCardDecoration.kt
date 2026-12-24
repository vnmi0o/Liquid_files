/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import androidx.core.content.ContextCompat
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceGroupAdapter
import androidx.recyclerview.widget.RecyclerView
import me.zhanghai.android.files.R

/** Draws the rows between two category headers as one rounded, inset card. */
class GroupedCardDecoration(context: Context) : RecyclerView.ItemDecoration() {
    private val density = context.resources.displayMetrics.density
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
    private val titleBounds = android.graphics.Rect()

    override fun getItemOffsets(
        outRect: android.graphics.Rect, view: View, parent: RecyclerView, state: RecyclerView.State
    ) {
        val inset = columnInset(parent.width, density)
        outRect.left = inset
        outRect.right = inset
    }

    override fun onDraw(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        val adapter = parent.adapter as? PreferenceGroupAdapter ?: return
        val count = adapter.itemCount
        val inset = columnInset(parent.width, density)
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
            clipToCard(
                child, pos == 0 || adapter.getItem(pos - 1) is PreferenceCategory,
                pos == count - 1 || adapter.getItem(pos + 1) is PreferenceCategory
            )
            if (!inRun) {
                inRun = true
                runTop = child.top + child.translationY
                runStartsAbove = i == 0 && pos > 0 && adapter.getItem(pos - 1) !is PreferenceCategory
            }
            runBottom = child.bottom + child.translationY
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
            val y = child.bottom + child.translationY
            canvas.drawLine(child.left + dividerStart(child), y, parent.width - inset.toFloat(), y, dividerPaint)
        }
    }

    /** Keeps a row's press and focus highlight inside the card's rounded corners. */
    private fun clipToCard(row: View, first: Boolean, last: Boolean) {
        val outline = row.outlineProvider as? RowOutline
        if (outline == null) {
            row.outlineProvider = RowOutline(radius, first, last)
            row.clipToOutline = true
        } else if (outline.first != first || outline.last != last) {
            outline.first = first
            outline.last = last
            row.invalidateOutline()
        }
    }

    private class RowOutline(
        private val radius: Float, var first: Boolean, var last: Boolean
    ) : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            // A corner that must stay square is pushed out of the row, where nothing is drawn.
            val extra = radius.toInt()
            outline.setRoundRect(
                0, if (first) 0 else -extra, view.width,
                view.height + if (last) 0 else extra, radius
            )
        }
    }

    /** Where the divider under [row] starts: at the title when the row has an icon column. */
    private fun dividerStart(row: View): Float {
        val title = row.findViewById<View>(android.R.id.title)
        val icon = row.findViewById<View>(android.R.id.icon)
        if (row !is ViewGroup || title == null || icon == null || icon.visibility == View.GONE) {
            return dividerInset
        }
        titleBounds.set(0, 0, title.width, title.height)
        row.offsetDescendantRectToMyCoords(title, titleBounds)
        return titleBounds.left.toFloat()
    }

    companion object {
        private const val MIN_INSET_DP = 16
        private const val MAX_COLUMN_DP = 640

        /** The side margin that keeps the cards a readable, centred column on wide windows. */
        fun columnInset(width: Int, density: Float): Int =
            ((width - MAX_COLUMN_DP * density) / 2).coerceAtLeast(MIN_INSET_DP * density).toInt()
    }
}
