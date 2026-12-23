/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.selection

object OutermostItems {
    /** Leaves out the [items] that are somewhere inside another one of them. */
    fun <T : Any> of(items: List<T>, parent: (T) -> T?): List<T> {
        val all = items.toSet()
        return items.filter { item ->
            generateSequence(parent(item)) { parent(it) }.none { it in all }
        }
    }
}
