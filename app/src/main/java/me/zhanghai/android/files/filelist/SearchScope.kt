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
    fun order(directory: String?, volumes: List<String>, forDestination: Boolean): List<String?> {
        val volume = directory?.let { path ->
            volumes.find { path == it || path.startsWith("$it/") }
        }
        return when {
            volume != null ->
                listOf(null) + listOf(volume).filter { it != directory } + (volumes - volume)
            forDestination -> volumes + null
            else -> listOf(null)
        }
    }
}
