/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

object HiddenPaths {
    private val privateAndroidDirectories = setOf("data", "obb")

    /** True for paths with a dot-prefixed segment and for other apps' Android/data and Android/obb. */
    fun isHidden(path: String): Boolean {
        val segments = path.split('/').filter { it.isNotEmpty() }
        if (segments.any { it.startsWith(".") }) {
            return true
        }
        val android = segments.indexOf("Android")
        return android >= 0 && isVolumeRoot(segments.take(android)) &&
            segments.getOrNull(android + 1) in privateAndroidDirectories
    }

    // /sdcard, /storage/<volume> or /storage/emulated/<user>
    private fun isVolumeRoot(segments: List<String>): Boolean =
        segments == listOf("sdcard") || (segments.firstOrNull() == "storage" && segments.size in 2..3)
}
