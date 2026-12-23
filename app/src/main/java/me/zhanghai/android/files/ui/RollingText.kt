/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

/** Which parts of a text stay and which change when it is replaced by another. Pure logic. */
object RollingText {
    /** A number with its separators, or a run of other characters without white space. */
    class Token(val start: Int, val end: Int, val isNumber: Boolean)

    // Arabic, Swiss and space-separated digit groups as well.
    private const val SEPARATORS = ".,'\u2019\u066B\u066C\u00A0\u202F"

    fun hasNumber(text: CharSequence): Boolean = text.any { it.isDigit() }

    /** [isBreak] tells whether a word must be split before the character at an index. */
    fun tokens(text: String, isBreak: (Int) -> Boolean = { false }): List<Token> {
        val tokens = mutableListOf<Token>()
        var index = 0
        while (index < text.length) {
            val start = index
            if (text[index].isDigit()) {
                ++index
                while (index < text.length && (text[index].isDigit() ||
                        (text[index] in SEPARATORS && index + 1 < text.length &&
                            text[index + 1].isDigit()))) {
                    ++index
                }
                tokens += Token(start, index, true)
            } else if (isSpace(text[index])) {
                ++index
            } else {
                ++index
                while (index < text.length && !text[index].isDigit() && !isSpace(text[index]) &&
                    !isBreak(index)) {
                    ++index
                }
                tokens += Token(start, index, false)
            }
        }
        return tokens
    }

    // Kotlin's isWhitespace() also covers the non-breaking ones.
    private fun isSpace(char: Char) = char.isWhitespace()

    /**
     * For each of [new] the index in [old] of what it takes over from, or -1. Keeps the order; a
     * number can become any other number, a word only stays itself.
     */
    fun match(old: List<String>, new: List<String>): IntArray {
        val best = Array(old.size + 1) { IntArray(new.size + 1) }
        for (i in old.indices.reversed()) {
            for (j in new.indices.reversed()) {
                val score = score(old[i], new[j])
                best[i][j] = maxOf(
                    best[i + 1][j], best[i][j + 1],
                    if (score > 0) score + best[i + 1][j + 1] else 0
                )
            }
        }
        val matches = IntArray(new.size) { -1 }
        var i = 0
        var j = 0
        while (i < old.size && j < new.size) {
            val score = score(old[i], new[j])
            when {
                score > 0 && best[i][j] == score + best[i + 1][j + 1] -> matches[j++] = i++
                best[i][j] == best[i + 1][j] -> ++i
                else -> ++j
            }
        }
        return matches
    }

    private fun score(old: String, new: String): Int =
        when {
            old == new -> 3
            old[0].isDigit() && new[0].isDigit() -> 2
            else -> 0
        }

    /** Approximate, as it only picks the direction to roll in. */
    fun valueOf(number: String): Double {
        val decimals = number.length - 1 - number.indexOfLast { !it.isDigit() }
        var value = 0.0
        for (char in number) {
            if (char.isDigit()) {
                value = value * 10 + Character.digit(char, 10)
            }
        }
        // Three digits after a separator are taken for a group.
        if (decimals != number.length && decimals != 3) {
            repeat(decimals) { value /= 10 }
        }
        return value
    }
}
