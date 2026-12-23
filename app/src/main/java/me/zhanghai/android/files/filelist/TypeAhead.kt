/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

/**
 * Typing a name jumps to it, as in File Explorer: letters typed quickly after each other make up
 * the start of a name, and one letter typed again goes to the next name starting with it.
 */
class TypeAhead(private val timeoutMillis: Long = TIMEOUT_MILLIS) {
    private var typed = ""
    private var typedAt = 0L

    fun isActive(now: Long): Boolean = typed.isNotEmpty() && now - typedAt <= timeoutMillis

    fun reset() {
        typed = ""
    }

    /** The position to jump to from [current], which may be -1, or -1 when no name matches. */
    fun type(text: String, now: Long, current: Int, count: Int, nameAt: (Int) -> String): Int {
        typed = if (isActive(now)) typed + text else text
        typedAt = now
        if (count <= 0) {
            return -1
        }
        val isRepeat = typed.length > text.length && typed.length % text.length == 0 &&
            typed == text.repeat(typed.length / text.length)
        val prefix = if (isRepeat) text else typed
        // A longer prefix may still be the current name; a single letter moves on.
        val first = if (current !in 0..<count) 0 else if (prefix == text) current + 1 else current
        for (offset in 0..<count) {
            val index = (first + offset) % count
            if (nameAt(index).startsWith(prefix, ignoreCase = true)) {
                return index
            }
        }
        return -1
    }

    companion object {
        private const val TIMEOUT_MILLIS = 1000L
    }
}
