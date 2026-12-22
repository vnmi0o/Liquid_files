/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.trash

import java.net.URLDecoder
import java.net.URLEncoder

/** What is remembered about a trashed item; [originalPath] is relative to its volume. */
data class TrashInfo(val originalPath: String, val deletedMillis: Long)

/** The text stored next to each item. The last line tells a complete file from a cut-off one. */
object TrashInfoCodec {
    private const val HEADER = "LiquidFilesTrash 1"
    private const val DELETED = "deleted="
    private const val PATH = "path="
    private const val END = "end"

    fun encode(info: TrashInfo): String {
        val path = URLEncoder.encode(info.originalPath, "UTF-8")
        return "$HEADER\n$DELETED${info.deletedMillis}\n$PATH$path\n$END\n"
    }

    fun decode(text: String): TrashInfo? {
        val lines = text.split('\n')
        if (lines.size != 5 || lines[0] != HEADER || !lines[1].startsWith(DELETED) ||
            !lines[2].startsWith(PATH) || lines[3] != END || lines[4].isNotEmpty()) {
            return null
        }
        val deletedMillis = lines[1].removePrefix(DELETED).toLongOrNull() ?: return null
        val path = try {
            URLDecoder.decode(lines[2].removePrefix(PATH), "UTF-8")
        } catch (e: IllegalArgumentException) {
            return null
        }
        return if (TrashPaths.isSafe(path)) TrashInfo(path, deletedMillis) else null
    }
}
