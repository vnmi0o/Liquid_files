/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

object RecentFilesFilter {
    private val privateAndroidDirectories = setOf("data", "obb")

    /** Hides dot-files and folders (including trashed media) and other apps' private storage. */
    fun isUserVisible(path: String): Boolean {
        val segments = path.split('/').filter { it.isNotEmpty() }
        if (segments.any { it.startsWith(".") }) {
            return false
        }
        val android = segments.indexOf("Android")
        if (android >= 0 && isVolumeRoot(segments.take(android)) &&
            segments.getOrNull(android + 1) in privateAndroidDirectories) {
            return false
        }
        return true
    }

    // /sdcard, /storage/<volume> or /storage/emulated/<user>
    private fun isVolumeRoot(segments: List<String>): Boolean =
        segments == listOf("sdcard") || (segments.firstOrNull() == "storage" && segments.size in 2..3)
}
