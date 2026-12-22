/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.Typeface
import android.text.TextPaint
import android.text.format.DateUtils
import android.util.TypedValue
import android.view.View
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import me.zhanghai.android.fastscroll.FastScroller
import me.zhanghai.android.fastscroll.FastScrollerBuilder
import me.zhanghai.android.fastscroll.PopupStyles
import me.zhanghai.android.files.R
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.filelist.FileListAdapter
import me.zhanghai.android.files.util.getColorStateListByAttr
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Month headers in the photo grid. They are drawn in room made above a month's first row, not
 * items of their own, so every position in the list stays a file: selecting, dragging, pinching
 * and previewing work as they do in a folder.
 */
class CategoryMonths private constructor(
    private val list: RecyclerView,
    private val layoutManager: GridLayoutManager,
    private val adapter: FileListAdapter,
    private val isEnabled: () -> Boolean
) : RecyclerView.ItemDecoration() {
    private val context = list.context
    private val density = context.resources.displayMetrics.density
    private val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
        textSize = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP, TEXT_SP, context.resources.displayMetrics
        )
        typeface = Typeface.DEFAULT_BOLD
        color = context.getColorStateListByAttr(android.R.attr.textColorPrimary).defaultColor
    }
    private val baseAlpha = paint.alpha
    private val margin = context.resources.getDimensionPixelSize(R.dimen.screen_edge_margin)
    private val paddingBottom = (PADDING_BOTTOM_DP * density).roundToInt()

    val headerHeight = (PADDING_TOP_DP * density).roundToInt() + paddingBottom +
        ceil(paint.descent() - paint.ascent()).toInt()

    private var items: List<FileItem>? = null
    private var itemSections: ListSections? = null

    /** Null while the list has no headers. */
    val sections: ListSections?
        get() {
            val newItems = adapter.list
            // Empty first: the settings are not loaded before there is a list.
            if (newItems.isEmpty() || !isEnabled()) {
                return null
            }
            if (newItems !== items) {
                items = newItems
                itemSections = ListSections.byMonth(newItems.size) { modifiedMillis(newItems[it]) }
            }
            return itemSections
        }

    private val spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
        // The last file of a month takes the rest of its row, so that the next month starts one.
        override fun getSpanSize(position: Int): Int {
            val sections = sections?.takeIf { position in it } ?: return 1
            if (!sections.isLastInSection(position)) {
                return 1
            }
            val spanCount = layoutManager.spanCount
            return spanCount - sections.indexInSection(position) % spanCount
        }

        override fun getSpanIndex(position: Int, spanCount: Int): Int {
            val sections = sections?.takeIf { position in it } ?: return position % spanCount
            return sections.indexInSection(position) % spanCount
        }
    }

    override fun getItemOffsets(
        outRect: Rect,
        view: View,
        parent: RecyclerView,
        state: RecyclerView.State
    ) {
        outRect.setEmpty()
        val sections = sections ?: return
        val position = parent.getChildAdapterPosition(view)
        if (position !in sections) {
            return
        }
        val spanCount = layoutManager.spanCount
        if (sections.indexInSection(position) < spanCount) {
            outRect.top = headerHeight
        }
        // A file that takes more of its row is still as wide as the others.
        val extraSpans = (view.layoutParams as GridLayoutManager.LayoutParams).spanSize - 1
        if (extraSpans > 0) {
            val width = parent.width - parent.paddingLeft - parent.paddingRight
            val extra = width * extraSpans / spanCount
            if (parent.layoutDirection == View.LAYOUT_DIRECTION_RTL) {
                outRect.left = extra
            } else {
                outRect.right = extra
            }
        }
    }

    override fun onDraw(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        val sections = sections ?: return
        val isRtl = parent.layoutDirection == View.LAYOUT_DIRECTION_RTL
        for (index in 0..<parent.childCount) {
            val child = parent.getChildAt(index)
            val position = parent.getChildAdapterPosition(child)
            if (position !in sections || sections.indexInSection(position) != 0) {
                continue
            }
            val text = formatMonth(context, modifiedMillis(adapter.getItem(position)))
            val x = if (isRtl) parent.width - margin - paint.measureText(text) else margin.toFloat()
            // Moves and fades with its row.
            val y = child.top + child.translationY - paddingBottom - paint.descent()
            paint.alpha = (baseAlpha * child.alpha).toInt()
            canvas.drawText(text, x, y, paint)
        }
    }

    private fun attach() {
        layoutManager.spanSizeLookup = spanSizeLookup
        list.addItemDecoration(this)
        // Files that only move to another place in the grid are not bound again.
        adapter.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
            override fun onItemRangeInserted(positionStart: Int, itemCount: Int) =
                list.invalidateItemDecorations()

            override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) =
                list.invalidateItemDecorations()

            override fun onItemRangeMoved(fromPosition: Int, toPosition: Int, itemCount: Int) =
                list.invalidateItemDecorations()
        })
    }

    fun popupText(position: Int): CharSequence =
        if (sections != null) {
            formatMonth(context, modifiedMillis(adapter.getItem(position)))
        } else {
            adapter.getPopupText(list, position)
        }

    companion object {
        private const val TEXT_SP = 17f
        private const val PADDING_TOP_DP = 16
        private const val PADDING_BOTTOM_DP = 6
        private const val POPUP_TEXT_SP = 16f

        /** Adds the headers, for while [isEnabled], and returns a fast scroller that knows them. */
        fun attach(
            list: RecyclerView,
            layoutManager: GridLayoutManager,
            adapter: FileListAdapter,
            isEnabled: () -> Boolean
        ): FastScroller {
            val months = CategoryMonths(list, layoutManager, adapter, isEnabled)
            months.attach()
            return FastScrollerBuilder(list)
                .useMd2Style()
                .setViewHelper(CategoryScrollHelper(list, layoutManager, months))
                .setPopupStyle {
                    PopupStyles.MD2.accept(it)
                    it.setTextSize(TypedValue.COMPLEX_UNIT_SP, POPUP_TEXT_SP)
                }
                .build()
        }

        private fun modifiedMillis(file: FileItem): Long =
            file.attributes.lastModifiedTime().toMillis()

        private fun formatMonth(context: Context, millis: Long): String =
            DateUtils.formatDateTime(
                context, millis,
                DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NO_MONTH_DAY or
                    DateUtils.FORMAT_SHOW_YEAR
            )
    }
}
