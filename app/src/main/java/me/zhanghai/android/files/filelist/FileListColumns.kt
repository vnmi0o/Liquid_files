/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.content.Context
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.widget.TextViewCompat
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.AppBarLayout
import me.zhanghai.android.files.R
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.file.fileSize
import me.zhanghai.android.files.file.formatShort
import me.zhanghai.android.files.file.getName
import me.zhanghai.android.files.filelist.FileSortOptions.By
import me.zhanghai.android.files.filelist.FileSortOptions.Order
import me.zhanghai.android.files.ui.CollapseMath
import me.zhanghai.android.files.util.getColorStateListByAttr
import me.zhanghai.android.files.util.getDimensionPixelSize
import me.zhanghai.android.files.util.getResourceIdByAttr
import kotlin.math.roundToInt

/** Widths of the columns beside the name. */
data class FileColumnWidths(val date: Int, val size: Int, val kind: Int)

object FileColumnsMath {
    private const val MIN_WIDTH_DP = 600
    private const val DATE_DP = 96f
    private const val SIZE_DP = 80f
    private const val KIND_DP = 116f

    // The icon at the start of a row and the margins at both ends.
    private const val ENDS_DP = 104f
    private const val MIN_NAME_DP = 148f

    /** In dp, or null where the list is too narrow and keeps its two-line rows. */
    fun widths(widthDp: Int, fontScale: Float): FileColumnWidths? {
        val scale = fontScale.coerceAtLeast(1f)
        val columns = (DATE_DP + SIZE_DP + KIND_DP) * scale
        val spare = widthDp - ENDS_DP - columns - MIN_NAME_DP * scale
        if (widthDp < MIN_WIDTH_DP || spare < 0f) {
            return null
        }
        // Most of the extra room is for names. In steps, because new widths rebind the rows, which
        // must not happen for every pixel that the sidebar or a window edge moves.
        val extra = ((spare / 150f).toInt() * 16f).coerceAtMost(48f)
        return FileColumnWidths(
            (DATE_DP * scale + extra).roundToInt(), (SIZE_DP * scale + extra / 2).roundToInt(),
            (KIND_DP * scale + extra).roundToInt()
        )
    }

    /** What a tap on the header of [by] sorts by: again on the same one turns the order over. */
    fun sort(current: FileSortOptions, by: By): Pair<By, Order> {
        val order = when {
            current.by == by ->
                if (current.order == Order.ASCENDING) Order.DESCENDING else Order.ASCENDING
            // The newest and the largest are what one looks for.
            by == By.LAST_MODIFIED || by == By.SIZE -> Order.DESCENDING
            else -> Order.ASCENDING
        }
        return by to order
    }
}

/** The date, size and kind of one row; the adapter creates it for rows with columns only. */
class FileColumnCells(row: ViewGroup) {
    private val date = createCell(row, Gravity.START)
    private val size = createCell(row, Gravity.END)
    private val kind = createCell(row, Gravity.START)

    private fun createCell(row: ViewGroup, side: Int): TextView {
        val context = row.context
        val cell = TextView(context).apply {
            TextViewCompat.setTextAppearance(
                this, context.getResourceIdByAttr(
                    androidx.appcompat.R.attr.textAppearanceListItemSecondary
                )
            )
            setTextColor(context.getColorStateListByAttr(android.R.attr.textColorSecondary))
            setTextSize(
                TypedValue.COMPLEX_UNIT_PX,
                context.resources.getDimension(R.dimen.lf_file_row_detail_size)
            )
            // Digits of one width, so that dates and sizes line up from row to row.
            fontFeatureSettings = "tnum"
            gravity = side or Gravity.CENTER_VERTICAL
            isDuplicateParentStateEnabled = true
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPaddingRelative(FileListColumns.cellPadding(context), 0, 0, 0)
        }
        row.addView(
            cell, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        return cell
    }

    /** [widths] are in pixels. */
    fun bind(file: FileItem, widths: FileColumnWidths) {
        setWidth(date, widths.date)
        setWidth(size, widths.size)
        setWidth(kind, widths.kind)
        val context = date.context
        val attributes = file.attributes
        date.text = attributes.lastModifiedTime().toInstant().formatShort(context)
        size.text = if (attributes.isDirectory) {
            context.getString(R.string.lf_column_no_size)
        } else {
            attributes.fileSize.formatHumanReadable(context)
        }
        kind.text = file.mimeType.getName(file.extension, context)
    }

    private fun setWidth(cell: View, width: Int) {
        if (cell.layoutParams.width != width) {
            cell.updateLayoutParams { this.width = width }
        }
    }
}

/**
 * The column headers over the list on wide windows. They belong to the large title, so they fold
 * away with it, and sort through the same setting as the menu.
 */
class FileListColumns(
    private val list: RecyclerView,
    private val adapter: FileListAdapter,
    private val titleBlock: ViewGroup,
    appBarLayout: AppBarLayout,
    private val sortOptions: () -> FileSortOptions,
    private val setSort: (By, Order) -> Unit
) {
    private class Header(val view: View, val label: TextView, val arrow: ImageView)

    private val context = list.context
    private var bar: LinearLayout? = null
    private var barAlpha = 1f
    private val headers = mutableMapOf<By, Header>()

    /** False for the grid. */
    var isList = false
        set(value) {
            field = value
            update()
        }

    /** Results have an order of their own. */
    var isSearching = false
        set(value) {
            field = value
            updateBar()
        }

    init {
        list.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft) {
                // Rows cannot be changed during a layout.
                list.post {
                    if (list.isAttachedToWindow) {
                        update()
                    }
                }
            }
        }
        appBarLayout.addOnOffsetChangedListener { layout, offset ->
            barAlpha = CollapseMath.breadcrumbAlpha(
                CollapseMath.collapsedFraction(offset, layout.totalScrollRange)
            )
            bar?.alpha = barAlpha
        }
    }

    private fun update() {
        // Before the first layout nothing is known yet; the rows are not there either.
        val width = list.width
        val metrics = context.resources
        val density = metrics.displayMetrics.density
        val widths = if (isList && width > 0) {
            FileColumnsMath.widths((width / density).toInt(), metrics.configuration.fontScale)
        } else {
            null
        }
        adapter.columnWidths = widths?.let {
            FileColumnWidths(
                (it.date * density).roundToInt(), (it.size * density).roundToInt(),
                (it.kind * density).roundToInt()
            )
        }
        updateBar()
    }

    private fun updateBar() {
        val widths = adapter.columnWidths
        if (widths == null || isSearching) {
            bar?.isVisible = false
            return
        }
        val bar = this.bar ?: createBar().also { this.bar = it }
        bar.isVisible = true
        headers[By.LAST_MODIFIED]!!.view.updateLayoutParams { width = widths.date }
        headers[By.SIZE]!!.view.updateLayoutParams { width = widths.size }
        headers[By.TYPE]!!.view.updateLayoutParams { width = widths.kind }
        onSortChanged()
    }

    fun onSortChanged() {
        if (bar == null) {
            return
        }
        val options = sortOptions()
        for ((by, header) in headers) {
            val isSorted = by == options.by
            header.arrow.isInvisible = !isSorted
            header.arrow.rotation = if (options.order == Order.ASCENDING) 0f else 180f
            header.label.setTextColor(
                context.getColorStateListByAttr(
                    if (isSorted) {
                        android.R.attr.textColorPrimary
                    } else {
                        android.R.attr.textColorSecondary
                    }
                )
            )
            ViewCompat.setStateDescription(
                header.view, when {
                    !isSorted -> null
                    options.order == Order.ASCENDING ->
                        context.getString(R.string.lf_column_sorted_ascending)
                    else -> context.getString(R.string.lf_column_sorted_descending)
                }
            )
        }
    }

    private fun createBar(): LinearLayout {
        val bar = LinearLayout(context)
        bar.alpha = barAlpha
        val touchTarget = context.getDimensionPixelSize(R.dimen.touch_target_size)
        // The same dimensions as in file_item_list.xml, so that headers stand over their cells.
        bar.setPaddingRelative(
            context.getDimensionPixelSize(R.dimen.screen_edge_margin_minus_4dp) + touchTarget +
                context.getDimensionPixelSize(
                    R.dimen.content_start_from_screen_edge_margin_minus_44dp
                ),
            0,
            context.getDimensionPixelSize(R.dimen.screen_edge_margin),
            0
        )
        addHeader(bar, By.NAME, R.string.file_list_action_sort_by_name, false)
        addHeader(bar, By.LAST_MODIFIED, R.string.lf_column_date, false)
        addHeader(bar, By.SIZE, R.string.file_list_action_sort_by_size, true)
        addHeader(bar, By.TYPE, R.string.lf_column_kind, false)
        titleBlock.addView(
            bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, touchTarget)
        )
        return bar
    }

    private fun addHeader(bar: LinearLayout, by: By, titleRes: Int, isAtEnd: Boolean) {
        val label = TextView(context).apply {
            setText(titleRes)
            TextViewCompat.setTextAppearance(
                this,
                context.getResourceIdByAttr(
                    androidx.appcompat.R.attr.textAppearanceListItemSecondary
                )
            )
            setTextSize(
                TypedValue.COMPLEX_UNIT_PX,
                context.resources.getDimension(R.dimen.lf_file_row_detail_size)
            )
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val arrow = ImageView(context).apply {
            setImageResource(R.drawable.lf_sort_arrow)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val header = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL or if (isAtEnd) Gravity.END else Gravity.START
            setPaddingRelative(if (by == By.NAME) 0 else cellPadding(context), 0, 0, 0)
            setBackgroundResource(
                context.getResourceIdByAttr(androidx.appcompat.R.attr.selectableItemBackground)
            )
            contentDescription = label.text
            setOnClickListener {
                val (newBy, order) = FileColumnsMath.sort(sortOptions(), by)
                setSort(newBy, order)
            }
        }
        val labelParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        // Numbers end at the cell's edge, so there the arrow goes before the title.
        if (isAtEnd) {
            header.addView(arrow)
            header.addView(label, labelParams)
        } else {
            header.addView(label, labelParams)
            header.addView(arrow)
        }
        ViewCompat.setAccessibilityDelegate(header, object : AccessibilityDelegateCompat() {
            override fun onInitializeAccessibilityNodeInfo(
                host: View,
                info: AccessibilityNodeInfoCompat
            ) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = Button::class.java.name
                info.addAction(
                    AccessibilityActionCompat(
                        AccessibilityNodeInfoCompat.ACTION_CLICK,
                        context.getString(
                            if (sortOptions().by == by) {
                                R.string.lf_column_reverse
                            } else {
                                R.string.lf_column_sort
                            }
                        )
                    )
                )
            }
        })
        bar.addView(
            header,
            if (by == By.NAME) {
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            } else {
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT)
            }
        )
        headers[by] = Header(header, label, arrow)
    }

    companion object {
        private const val CELL_PADDING_DP = 16

        fun cellPadding(context: Context): Int =
            (CELL_PADDING_DP * context.resources.displayMetrics.density).roundToInt()
    }
}
