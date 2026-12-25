/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

object HiddenPaths {
    private val privateAndroidDirectories = setOf("data", "obb")

    /** True for paths with a dot-prefixed segment and for other apps' Android/data and Android/obb. */
    fun isHidden(path: String): Boolean = hasDotName(path) || isOtherAppStorage(path)

    /**
     * True when [path] has a dot name below [root], whose own dot names don't count. A path outside
     * of [root] is checked as a whole.
     */
    fun isHiddenBelow(path: String, root: String): Boolean {
        val base = root.trimEnd('/')
        return path != base && hasDotName(path.removePrefix("$base/"))
    }

    /** Android/data and Android/obb of a storage volume, which cannot be read without root. */
    fun isOtherAppStorage(path: String): Boolean {
        // Asked of every file on the device by the storage scan, and almost none are in there.
        if (!path.contains("Android")) {
            return false
        }
        val segments = segmentsOf(path)
        val android = segments.indexOf("Android")
        return android >= 0 && isVolumeRoot(segments.take(android)) &&
            segments.getOrNull(android + 1) in privateAndroidDirectories
    }

    // Without splitting the path, for the same reason.
    private fun hasDotName(path: String): Boolean = path.startsWith(".") || path.contains("/.")

    private fun segmentsOf(path: String): List<String> = path.split('/').filter { it.isNotEmpty() }

    // /sdcard, /storage/<volume> or /storage/emulated/<user>
    private fun isVolumeRoot(segments: List<String>): Boolean =
        segments == listOf("sdcard") || (segments.firstOrNull() == "storage" && segments.size in 2..3)
}
