/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

object RecentList {
    /** Puts [item] first, drops any older item with the same key, and keeps at most [max] items. */
    fun <T, K> record(list: List<T>, item: T, max: Int, key: (T) -> K): List<T> {
        if (max <= 0) {
            return emptyList()
        }
        val itemKey = key(item)
        return (listOf(item) + list.filter { key(it) != itemKey }).take(max)
    }
}
