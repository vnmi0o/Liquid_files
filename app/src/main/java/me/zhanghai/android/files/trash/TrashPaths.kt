/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.trash

/** Path and name rules of the Trash, on plain strings. Relative paths are relative to a volume. */
object TrashPaths {
    const val DIRECTORY = ".LiquidFilesTrash"

    private const val MAX_NAME_BYTES = 255

    /** True for the Trash folder itself and everything in it. */
    fun isInTrash(path: String): Boolean =
        path.split('/').any { it.equals(DIRECTORY, ignoreCase = true) }

    /** False for anything that could point outside the volume or into the Trash itself. */
    fun isSafe(relativePath: String): Boolean {
        val segments = relativePath.split('/')
        // U+FFFD stands for bytes that are not text: such a name cannot be written back exactly.
        return segments.none { it.isEmpty() || it == "." || it == ".." } &&
            relativePath.none { it == '\u0000' || it == '\uFFFD' } &&
            !segments.first().equals(DIRECTORY, ignoreCase = true)
    }

    /**
     * Android/data and Android/obb are separate mounts, which nothing can be renamed out of, so
     * they and the Android folder that holds them are left out.
     */
    fun isTrashable(relativePath: String): Boolean {
        if (!isSafe(relativePath)) {
            return false
        }
        val segments = relativePath.split('/')
        if (!segments[0].equals("Android", ignoreCase = true)) {
            return true
        }
        return segments.size > 1 && !segments[1].equals("data", ignoreCase = true) &&
            !segments[1].equals("obb", ignoreCase = true)
    }

    /** "photo.jpg", "photo (1).jpg", "photo (2).jpg"; the extension stays last. */
    fun numberedName(name: String, number: Int, isDirectory: Boolean): String {
        if (number == 0) {
            return name
        }
        var dot = if (isDirectory) -1 else name.lastIndexOf('.')
        if (dot > TAR.length && name.substring(0, dot).endsWith(TAR, ignoreCase = true)) {
            dot -= TAR.length
        }
        val extension = if (dot > 0) name.substring(dot) else ""
        val suffix = " ($number)$extension"
        var base = name.removeSuffix(extension)
        while (base.length > 1 && (base + suffix).toByteArray().size > MAX_NAME_BYTES) {
            base = base.dropLast(if (base.last().isLowSurrogate()) 2 else 1)
        }
        return base + suffix
    }

    private const val TAR = ".tar"
}
