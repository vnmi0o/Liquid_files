/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.content.res.Resources
import android.graphics.Rect
import android.view.View
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import me.zhanghai.android.files.R
import me.zhanghai.android.files.settings.FloatSettingLiveData
import me.zhanghai.android.files.settings.SettingLiveData
import me.zhanghai.android.files.util.valueCompat
import kotlin.math.ceil
import kotlin.math.roundToInt

/** What the grid says about a file: always its name, and more where there is room. */
enum class GridDetail { NAME, SIZE, DATE_AND_SIZE }

object FileGridMath {
    /** Of the tiles in file_item_grid.xml. */
    const val TILE_ASPECT_RATIO = 1.2f

    private const val CELL_DP = 140f
    private const val MAX_CELL_DP = 340f
    private const val MIN_SIZE_TILE_DP = 76f
    private const val MIN_DATE_TILE_DP = 160f
    private val THUMBNAIL_WIDTHS = intArrayOf(192, 288, 432, 648, 972)

    /** Larger text gets wider cells, so names stay readable. */
    private fun fontFactor(fontScale: Float): Float =
        1f + (fontScale - 1f).coerceIn(0f, 1f) * 0.35f

    /** Columns for a list [widthDp] wide, with cells [zoom] times as wide as by default. */
    fun columns(widthDp: Int, fontScale: Float, zoom: Float = 1f): Int =
        (widthDp / (CELL_DP * fontFactor(fontScale) * zoom)).roundToInt().coerceAtLeast(2)

    /** The zoom that gives [columns] at this width, and cells of the same size at any other. */
    fun zoom(widthDp: Int, fontScale: Float, columns: Int): Float =
        widthDp / (CELL_DP * fontFactor(fontScale) * columns)

    /** What fits in one line under a tile [tileDp] wide. */
    fun detail(tileDp: Float, fontScale: Float): GridDetail =
        when {
            tileDp < MIN_SIZE_TILE_DP * fontScale -> GridDetail.NAME
            tileDp < MIN_DATE_TILE_DP * fontScale -> GridDetail.SIZE
            else -> GridDetail.DATE_AND_SIZE
        }

    /**
     * How wide to load the picture for a tile of [tileWidth], both in pixels. In steps, so that
     * nearly equal tiles share what is stored.
     */
    fun thumbnailWidth(tileWidth: Int): Int =
        THUMBNAIL_WIDTHS.firstOrNull { it >= tileWidth } ?: THUMBNAIL_WIDTHS.last()

    /** The columns one can pinch to; the default is always among them. */
    fun columnRange(widthDp: Int, fontScale: Float, minCellDp: Float): IntRange {
        val default = columns(widthDp, fontScale)
        val fewest = ceil(widthDp / MAX_CELL_DP).toInt().coerceIn(2, default)
        val most = (widthDp / (minCellDp * fontFactor(fontScale))).toInt().coerceAtLeast(default)
        return fewest..most
    }

    /**
     * How far a cell in [column] is inset at its start and end, so that all cells are equally wide
     * with [edge] at the sides of the list and [gap] between them.
     */
    fun insets(column: Int, columns: Int, width: Int, edge: Int, gap: Int): Pair<Int, Int> {
        val slot = width.toFloat() / columns
        val cell = (width - 2f * edge - (columns - 1) * gap) / columns
        if (cell <= 0f) {
            return 0 to 0
        }
        val start = edge + column * (cell + gap - slot)
        return start.roundToInt() to (slot - cell - start).roundToInt()
    }
}

/** The size of the grid's cells, as last pinched; the same for all folders. */
object FileGridSize {
    val folderZoom: SettingLiveData<Float> =
        FloatSettingLiveData(R.string.pref_key_grid_zoom, R.dimen.pref_default_value_grid_zoom)

    /** For the Images and Videos categories, where one may want far smaller tiles. */
    val mediaZoom: SettingLiveData<Float> = FloatSettingLiveData(
        R.string.pref_key_media_grid_zoom, R.dimen.pref_default_value_grid_zoom
    )

    fun columnRange(widthDp: Int, resources: Resources): IntRange {
        val minCellDp = resources.getDimension(R.dimen.lf_grid_min_cell_width) /
            resources.displayMetrics.density
        return FileGridMath.columnRange(widthDp, resources.configuration.fontScale, minCellDp)
    }

    fun columns(
        widthDp: Int,
        resources: Resources,
        setting: SettingLiveData<Float> = folderZoom
    ): Int {
        val fontScale = resources.configuration.fontScale
        val zoom = setting.valueCompat.takeIf { it > 0f } ?: 1f
        return FileGridMath.columns(widthDp, fontScale, zoom)
            .coerceIn(columnRange(widthDp, resources))
    }

    fun isDefault(
        widthDp: Int,
        resources: Resources,
        setting: SettingLiveData<Float> = folderZoom
    ): Boolean =
        columns(widthDp, resources, setting) ==
            FileGridMath.columns(widthDp, resources.configuration.fontScale)

    fun reset(setting: SettingLiveData<Float> = folderZoom) {
        setting.putValue(1f)
    }

    fun setColumns(
        columns: Int,
        widthDp: Int,
        resources: Resources,
        setting: SettingLiveData<Float> = folderZoom
    ) {
        setting.putValue(FileGridMath.zoom(widthDp, resources.configuration.fontScale, columns))
    }
}

/** Lines the grid's tiles up with the screen's margins; does nothing while it is a list. */
class FileGridDecoration(
    private val isGrid: () -> Boolean
) : RecyclerView.ItemDecoration() {
    override fun getItemOffsets(
        outRect: Rect,
        view: View,
        parent: RecyclerView,
        state: RecyclerView.State
    ) {
        outRect.setEmpty()
        val columns = (parent.layoutManager as? GridLayoutManager)?.spanCount ?: return
        if (!isGrid() || parent.width == 0) {
            return
        }
        // From the position in the new list: spanIndex is still the old column for a tile that is
        // about to move, and the insets worked out from it would be kept.
        val position = parent.getChildAdapterPosition(view)
        if (position == RecyclerView.NO_POSITION) {
            return
        }
        val column = position % columns
        val resources = parent.resources
        // The cells have padding of their own, for the selection background around the tile.
        val padding = resources.getDimensionPixelSize(R.dimen.lf_grid_cell_padding)
        val edge = resources.getDimensionPixelSize(R.dimen.screen_edge_margin) - padding
        val gap = resources.getDimensionPixelSize(R.dimen.lf_grid_gap) - 2 * padding
        val width = parent.width - parent.paddingLeft - parent.paddingRight
        val (start, end) = FileGridMath.insets(column, columns, width, edge, gap)
        val isRtl = parent.layoutDirection == View.LAYOUT_DIRECTION_RTL
        outRect.left = if (isRtl) end else start
        outRect.right = if (isRtl) start else end
    }
}
