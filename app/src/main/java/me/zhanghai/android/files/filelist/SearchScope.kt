/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

/** Where a search looks: the current folder first, then the rest of the storage. */
object SearchScope {
    /**
     * The folders to search in order, with null for the current one. [directory] is null when the
     * current folder isn't local; only a search for a destination leaves such a folder.
     */
    fun order(
        directory: String?,
        volumes: List<String>,
        forDestination: Boolean,
        folderOnly: Boolean = false
    ): List<String?> {
        if (folderOnly) {
            return listOf(null)
        }
        val volume = directory?.let { path ->
            volumes.find { path == it || path.startsWith("$it/") }
        }
        val order = mutableListOf<String?>()
        if (volume != null) {
            order.add(null)
            if (volume != directory) {
                order.add(volume)
            }
            order.addAll(volumes.filter { it != volume })
        } else {
            if (forDestination) {
                order.addAll(volumes)
            }
            order.add(null)
        }
        return order
    }
}
