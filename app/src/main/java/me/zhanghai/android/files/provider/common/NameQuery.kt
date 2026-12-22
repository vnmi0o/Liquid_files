/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.provider.common

/**
 * What a file name must contain to be found: every word of the typed text, in any order. Keyboards
 * leave a space after a suggested word, so spaces around and between the words don't count.
 */
class NameQuery(text: String) {
    val words = text.split(' ', '\t', '\n', '\u00A0').filter { it.isNotEmpty() }

    private val phrase = words.joinToString(" ")

    val isEmpty: Boolean
        get() = words.isEmpty()

    fun matches(name: String): Boolean = words.all { name.contains(it, true) }

    /** How well a matching name fits. Lower is better. */
    fun rank(name: String): Int =
        when {
            name.equals(phrase, true) -> 0
            name.startsWith(phrase, true) -> 1
            name.contains(phrase, true) -> 2
            else -> 3
        }
}
