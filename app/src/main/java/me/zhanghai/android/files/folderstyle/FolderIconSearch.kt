/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.folderstyle

/** Finding an icon by what is typed, without Android so that it can be tested. */
object FolderIconSearch {
    private val SPACES = Regex("\\s+")

    /** Whether every word of [query] begins a word of [name] or of [keywords]. */
    fun matches(query: String, name: String, keywords: String): Boolean {
        val words = "$name $keywords".split(SPACES)
        return query.trim().split(SPACES).all { part ->
            words.any { it.startsWith(part, ignoreCase = true) }
        }
    }
}
