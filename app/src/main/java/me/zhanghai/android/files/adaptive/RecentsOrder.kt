/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

object RecentsOrder {
    /** By place in the history, where a folder counts from its last visit; [places] start at 0. */
    fun <T> comparator(
        places: Map<String, Int>,
        isNewestFirst: Boolean,
        path: (T) -> String
    ): Comparator<T> {
        val newestFirst = compareBy<T> { places[path(it)] ?: Int.MAX_VALUE }
        return if (isNewestFirst) newestFirst else Comparator { a, b -> newestFirst.compare(b, a) }
    }
}
