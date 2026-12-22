/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

object CategoryGridMath {
    /** The padding on each side that keeps content no wider than [maxWidth] and centred. */
    fun sideInset(width: Int, maxWidth: Int): Int = ((width - maxWidth) / 2).coerceAtLeast(0)
}
