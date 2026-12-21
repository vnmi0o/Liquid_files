/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

/** Pure maths for the collapsing large-title header, kept free of Android types for unit tests. */
object CollapseMath {
    /**
     * How far the app bar is collapsed: 0 fully expanded, 1 fully collapsed.
     *
     * @param offset the app bar's vertical offset (0 expanded, negative when scrolled up)
     * @param range the app bar's total scroll range in the same unit
     */
    fun collapsedFraction(offset: Int, range: Int): Float =
        if (range > 0) (-offset / range.toFloat()).coerceIn(0f, 1f) else 0f

    /** Alpha of the large title and subtitle: fully visible at the top, gone at 60% collapsed. */
    fun blockAlpha(fraction: Float): Float = (1f - fraction / 0.6f).coerceIn(0f, 1f)

    /** Alpha of the breadcrumbs, which fade a little sooner than the title: gone at 45%. */
    fun breadcrumbAlpha(fraction: Float): Float = (1f - fraction / 0.45f).coerceIn(0f, 1f)
}
