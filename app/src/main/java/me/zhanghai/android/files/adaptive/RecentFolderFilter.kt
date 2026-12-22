/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import me.zhanghai.android.files.home.HiddenPaths
import me.zhanghai.android.files.home.PrivatePaths

/** Which visited folders Recents may show. */
object RecentFolderFilter {
    /**
     * True for folders strictly inside a storage volume that can be read without root. The volume
     * roots and everything above them or elsewhere on the system are rejected.
     */
    fun isListable(path: String, storageRoot: String): Boolean {
        val segments = segmentsOf(path)
        if (".." in segments || PrivatePaths.isPrivate(path) ||
            HiddenPaths.isOtherAppStorage(path)) {
            return false
        }
        val root = segmentsOf(storageRoot)
        if (segments.size > root.size && segments.subList(0, root.size) == root) {
            return true
        }
        return when (segments.firstOrNull()) {
            "sdcard" -> segments.size > 1
            "storage" -> when (segments.getOrNull(1)) {
                // Other users' storage, or the folder holding all of them.
                null, "emulated" -> false
                "self" -> segments.getOrNull(2) == "primary" && segments.size > 3
                else -> segments.size > 2
            }
            else -> false
        }
    }

    /**
     * Drops folder entries that are gone, unreadable, or have nothing the Files list would show.
     * [list] returns the child names of a folder, or null when it cannot be listed.
     */
    fun filter(
        entries: List<RecentEntry>,
        storageRoot: String,
        showHidden: Boolean,
        list: (String) -> Array<String>?
    ): List<RecentEntry> =
        entries.filter { entry ->
            !entry.isDirectory || (
                isListable(entry.path, storageRoot) &&
                    (showHidden || !HiddenPaths.isHidden(entry.path)) &&
                    list(entry.path)?.any { name ->
                        (showHidden || !name.startsWith(".")) &&
                            !PrivatePaths.isPrivate("${entry.path}/$name")
                    } == true
                )
        }

    private fun segmentsOf(path: String): List<String> = path.split('/').filter { it.isNotEmpty() }
}
