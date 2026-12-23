/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

object VisitedFolderRename {
    /** Adds the new path of [oldPath], and of the folders in it, right before the old one. */
    fun add(
        folders: List<VisitedFolder>,
        oldPath: String,
        newPath: String,
        max: Int
    ): List<VisitedFolder> {
        // Shared storage ignores case, so there both names would be the same folder.
        val keepsOld = !oldPath.equals(newPath, ignoreCase = true)
        return folders.flatMap { folder ->
            if (folder.path == oldPath || folder.path.startsWith("$oldPath/")) {
                val renamed = folder.copy(path = newPath + folder.path.removePrefix(oldPath))
                if (keepsOld) listOf(renamed, folder) else listOf(renamed)
            } else {
                listOf(folder)
            }
        }.distinctBy { it.path }.take(max)
    }
}
