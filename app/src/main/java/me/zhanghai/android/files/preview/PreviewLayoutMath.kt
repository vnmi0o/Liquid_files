/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.preview

import kotlin.math.min
import kotlin.math.roundToInt

object PreviewLayoutMath {
    /** A page taller than this for its width is read down like a long picture. */
    private const val LONG_PAGE_RATIO = 2.5f

    private const val COMPACT_DP = 600
    private const val MIN_PANE_HOST_WIDTH_DP = 640
    private const val MIN_PANE_HOST_HEIGHT_DP = 480

    data class Card(
        val left: Int,
        val top: Int,
        val width: Int,
        val height: Int,
        /** Reaches the bottom edge of the window, so only its top corners are round. */
        val isDocked: Boolean
    )

    /**
     * Where the Quick Look card goes in a window of [width] by [height] pixels: a sheet from edge
     * to edge on compact windows, otherwise a centred card that is never wider than is
     * comfortable to read nor much taller than a page of its width.
     */
    fun card(width: Int, height: Int, insetTop: Int, insetBottom: Int, density: Float): Card {
        val widthDp = width / density
        val gap = (8 * density).roundToInt()
        if (widthDp < COMPACT_DP) {
            val top = insetTop + gap
            return Card(0, top, width, (height - top).coerceAtLeast(0), true)
        }
        val margin = if (height / density < 600) gap else (32 * density).roundToInt()
        val available = (height - insetTop - insetBottom - 2 * margin).coerceAtLeast(0)
        val cardWidth = (width * 0.82f).coerceIn(560 * density, 960 * density)
            .coerceAtMost(width - 2f * gap).roundToInt()
        val cardHeight = min(available, (cardWidth * 1.5f).roundToInt())
        return Card(
            (width - cardWidth) / 2, insetTop + margin + (available - cardHeight) / 2, cardWidth,
            cardHeight, false
        )
    }

    /**
     * The width of a page [ratio] times as high as wide so that the whole of it fits in
     * [maxWidth] by [maxHeight]; all of [maxWidth] for a very long page, or without a height.
     */
    fun fitPageWidth(maxWidth: Int, maxHeight: Int, ratio: Float): Int =
        if (maxHeight <= 0 || ratio <= 0f || ratio > LONG_PAGE_RATIO) {
            maxWidth
        } else {
            min(maxWidth, (maxHeight / ratio).roundToInt()).coerceAtLeast(1)
        }

    /**
     * The width of the docked preview pane beside a list, in dp, when list and pane share
     * [widthDp] (the window without the sidebar); 0 when there is no room for both.
     */
    fun paneWidthDp(widthDp: Int, heightDp: Int): Int =
        if (widthDp < MIN_PANE_HOST_WIDTH_DP || heightDp < MIN_PANE_HOST_HEIGHT_DP) {
            0
        } else {
            (widthDp * 0.36f).roundToInt().coerceIn(300, 440)
        }
}
