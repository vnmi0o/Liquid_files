/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

/** Pure maths for where a popup grows from, kept free of Android types for unit tests. */
object PopupPivot {
    /**
     * The pivot on one axis, relative to the popup: the anchor's centre clamped into the popup.
     * An anchor spanning the whole popup (a list row) has no useful centre, so [spanningPivot] is
     * used instead.
     */
    fun pivot(
        anchorStart: Int,
        anchorSize: Int,
        popupStart: Int,
        popupSize: Int,
        spanningPivot: Float
    ): Float =
        if (anchorStart <= popupStart && anchorStart + anchorSize >= popupStart + popupSize &&
            anchorSize > popupSize) {
            spanningPivot
        } else {
            (anchorStart + anchorSize / 2f - popupStart).coerceIn(0f, popupSize.toFloat())
        }

    /** Which third of the popup the pivot is in: 0, 1 or 2. */
    fun third(pivot: Float, size: Int): Int =
        when {
            pivot < size / 3f -> 0
            pivot > size * 2 / 3f -> 2
            else -> 1
        }
}
