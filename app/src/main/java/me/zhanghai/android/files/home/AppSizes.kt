/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

/** What StorageStatsManager reports for one app; [dataBytes] already includes [cacheBytes]. */
data class AppUsage(val appBytes: Long, val dataBytes: Long, val cacheBytes: Long) {
    val dataWithoutCacheBytes: Long get() = (dataBytes - cacheBytes).coerceAtLeast(0)
}

data class AppEntry(
    val packageName: String,
    val label: String,
    val apkBytes: Long,
    /** Null without usage access, when only the APK size is known. */
    val usage: AppUsage? = null
) {
    val sizeBytes: Long get() = usage?.let { it.appBytes + it.dataBytes } ?: apkBytes
}

object AppSizes {
    // ApplicationInfo.FLAG_SYSTEM and FLAG_UPDATED_SYSTEM_APP, repeated to keep this testable.
    const val FLAG_SYSTEM = 1
    const val FLAG_UPDATED_SYSTEM_APP = 1 shl 7

    /** Biggest first, then by name. */
    val order: Comparator<AppEntry> =
        compareByDescending<AppEntry> { it.sizeBytes }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.label }
            .thenBy { it.packageName }

    /**
     * The user's own apps, and the system ones they would recognise: those with an icon in the
     * launcher or an installed update. The hundreds of other system packages would bury them.
     */
    fun isListed(flags: Int, hasLauncherIcon: Boolean): Boolean =
        flags and FLAG_SYSTEM == 0 || flags and FLAG_UPDATED_SYSTEM_APP != 0 || hasLauncherIcon
}
