/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import androidx.activity.BackEventCompat

/** Where the pages of an interactive back swipe are. Distances are in pixels. */
object BackSlideMath {
    /** The page behind starts this share of the width to the side, as UIKit's does. */
    private const val PARALLAX = 0.3f
    private const val MAX_DIM = 0.12f
    // Holding the back button reports progress too, but there is no finger to follow.
    private const val BUTTON_PEEK = 0.25f
    private const val MIN_SETTLE_MS = 180f
    private const val MAX_SETTLE_MS = 350f

    /** 1 when the page leaves to the right, -1 to the left: away from the edge that was swiped. */
    fun direction(swipeEdge: Int, isRtl: Boolean): Int =
        when (swipeEdge) {
            BackEventCompat.EDGE_LEFT -> 1
            BackEventCompat.EDGE_RIGHT -> -1
            else -> if (isRtl) -1 else 1
        }

    /**
     * How far the page has moved. It stays under the finger, which the system's progress alone does
     * not on a wide screen. But after a release only the progress runs back to 0, while the touch
     * position stays where it was, so the smaller of the two counts.
     */
    fun offset(
        progress: Float,
        startX: Float,
        touchX: Float,
        swipeEdge: Int,
        direction: Int,
        width: Int
    ): Float {
        val reach = progress.coerceIn(0f, 1f) * width
        if (swipeEdge != BackEventCompat.EDGE_LEFT && swipeEdge != BackEventCompat.EDGE_RIGHT) {
            return reach * BUTTON_PEEK
        }
        val travel = (touchX - startX) * direction
        return if (travel.isNaN()) reach else travel.coerceIn(0f, reach)
    }

    /** The page behind trails the page in front and arrives together with it. */
    fun behindOffset(offset: Float, width: Int): Float = (offset - width) * PARALLAX

    fun dim(offset: Float, width: Int): Float =
        if (width <= 0) 0f else MAX_DIM * (1f - offset / width).coerceIn(0f, 1f)

    /** A shorter way left takes less time, but not so little that it reads as a jump. */
    fun settleMillis(from: Float, to: Float, width: Int): Long {
        val share = if (width <= 0) 0f else (Math.abs(to - from) / width).coerceIn(0f, 1f)
        return (MIN_SETTLE_MS + (MAX_SETTLE_MS - MIN_SETTLE_MS) * share).toLong()
    }
}
