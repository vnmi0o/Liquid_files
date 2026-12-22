/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

object HiddenPaths {
    private val privateAndroidDirectories = setOf("data", "obb")

    /** True for paths with a dot-prefixed segment and for other apps' Android/data and Android/obb. */
    fun isHidden(path: String): Boolean =
        segmentsOf(path).any { it.startsWith(".") } || isOtherAppStorage(path)

    /** Android/data and Android/obb of a storage volume, which cannot be read without root. */
    fun isOtherAppStorage(path: String): Boolean {
        val segments = segmentsOf(path)
        val android = segments.indexOf("Android")
        return android >= 0 && isVolumeRoot(segments.take(android)) &&
            segments.getOrNull(android + 1) in privateAndroidDirectories
    }

    private fun segmentsOf(path: String): List<String> = path.split('/').filter { it.isNotEmpty() }

    // /sdcard, /storage/<volume> or /storage/emulated/<user>
    private fun isVolumeRoot(segments: List<String>): Boolean =
        segments == listOf("sdcard") || (segments.firstOrNull() == "storage" && segments.size in 2..3)
}
