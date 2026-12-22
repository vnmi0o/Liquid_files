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
import me.zhanghai.android.files.R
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

    private var size: CharSequence? = null
    private var dateAndSize: CharSequence? = null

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

    /** Null for folders. */
    fun setDescription(size: CharSequence?, dateAndSize: CharSequence?) {
        this.size = size
        this.dateAndSize = dateAndSize
        updateDescription()
    }

    private fun updateDescription() {
        val text = when (detail) {
            GridDetail.NAME -> null
            GridDetail.SIZE -> size
            GridDetail.DATE_AND_SIZE -> dateAndSize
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
            tileWidth / metrics.density, resources.configuration.fontScale
        )
        if (newDetail == detail) {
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

    private companion object {
        const val ICON_FRACTION = 0.46f
        const val EXTENSION_MARGIN_DP = 4
        const val SMALL_NAME_SP = 12f
    }
}
