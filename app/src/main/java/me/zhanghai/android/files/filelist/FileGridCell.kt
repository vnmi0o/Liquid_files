/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.content.Context
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import me.zhanghai.android.files.R
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.file.fileSize
import me.zhanghai.android.files.file.formatShort
import me.zhanghai.android.files.ui.AspectRatioFrameLayout
import me.zhanghai.android.files.ui.CheckableForegroundLinearLayout
import kotlin.math.roundToInt

/** A cell of the grid, whose icon and texts follow its width from two columns to a dozen. */
class FileGridCell(
    context: Context,
    attrs: AttributeSet?
) : CheckableForegroundLinearLayout(context, attrs) {
    private lateinit var tile: AspectRatioFrameLayout
    private lateinit var icon: View
    private lateinit var extensionText: TextView
    private lateinit var durationText: View
    private lateinit var nameText: TextView
    private lateinit var descriptionText: TextView

    private var nameSize = 0f
    private var tileWidth = 0
    private var detail = GridDetail.SIZE

    private var file: FileItem? = null

    override fun onFinishInflate() {
        super.onFinishInflate()

        tile = getChildAt(0) as AspectRatioFrameLayout
        icon = findViewById(R.id.thumbnailIconImage)
        extensionText = findViewById(R.id.extensionText)
        durationText = findViewById(R.id.durationText)
        nameText = findViewById(R.id.nameText)
        descriptionText = findViewById(R.id.gridDescriptionText)
        nameSize = nameText.textSize
    }

    /** Folders are only named. */
    fun setFile(file: FileItem) {
        this.file = file
        updateDescription()
    }

    // Formats only what is shown, which on the smallest tiles is nothing.
    private fun updateDescription() {
        val attributes = file?.attributes?.takeIf { !it.isDirectory }
        val text = if (attributes == null || detail == GridDetail.NAME) {
            null
        } else {
            val size = attributes.fileSize.formatHumanReadable(context)
            if (detail == GridDetail.SIZE) {
                size
            } else {
                val date = attributes.lastModifiedTime().toInstant().formatShort(context)
                val both = date + context.getString(R.string.file_item_description_separator) + size
                // The date alone, rather than a size cut off half way.
                if (tileWidth > 0 && descriptionText.paint.measureText(both) > tileWidth) {
                    date
                } else {
                    both
                }
            }
        }
        descriptionText.isVisible = text != null
        descriptionText.text = text
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
        if (width > 0 && width != tileWidth) {
            tileWidth = width
            onTileWidthChanged()
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun onTileWidthChanged() {
        val metrics = resources.displayMetrics
        val tileHeight = tileWidth / tile.ratio
        val iconSize = tileHeight * ICON_FRACTION
        icon.layoutParams.width = iconSize.roundToInt()
        icon.layoutParams.height = iconSize.roundToInt()
        // Alpha, because whether it is visible depends on the file.
        val room = (tileHeight - iconSize) / 2
        extensionText.alpha =
            if (extensionText.lineHeight + EXTENSION_MARGIN_DP * metrics.density <= room) 1f else 0f

        val newDetail = FileGridMath.detail(
            columnTileWidth() / metrics.density, resources.configuration.fontScale
        )
        if (newDetail == detail) {
            if (detail == GridDetail.DATE_AND_SIZE) {
                updateDescription()
            }
            return
        }
        detail = newDetail
        val isSmall = detail == GridDetail.NAME
        nameText.setTextSize(
            TypedValue.COMPLEX_UNIT_PX,
            if (isSmall) {
                TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, SMALL_NAME_SP, metrics)
            } else {
                nameSize
            }
        )
        val margin = ((if (isSmall) 4 else 8) * metrics.density).roundToInt()
        (durationText.layoutParams as ViewGroup.MarginLayoutParams)
            .setMargins(margin, margin, margin, margin)
        updateDescription()
    }

    // The same for every column. The insets leave tiles a pixel or two apart, which must not give
    // neighbours different text.
    private fun columnTileWidth(): Int {
        val grid = parent as? RecyclerView ?: return tileWidth
        val columns = (grid.layoutManager as? GridLayoutManager)?.spanCount ?: return tileWidth
        return (grid.width - grid.paddingLeft - grid.paddingRight) / columns -
            resources.getDimensionPixelSize(R.dimen.lf_grid_gap)
    }

    private companion object {
        const val ICON_FRACTION = 0.46f
        const val EXTENSION_MARGIN_DP = 4
        const val SMALL_NAME_SP = 12f
    }
}
