/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.viewer.saveas

object SaveNames {
    /** [name], or if it [isTaken] the first of "name (1).ext", "name (2).ext"… that is not. */
    fun free(name: String, isTaken: (String) -> Boolean): String {
        if (!isTaken(name)) {
            return name
        }
        // A leading dot hides a file; it does not start an extension.
        val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
        val base = name.substring(0, dot)
        val extension = name.substring(dot)
        return generateSequence(1) { it + 1 }.map { "$base ($it)$extension" }.first { !isTaken(it) }
    }
}
