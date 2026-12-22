/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import java.io.File

/**
 * Name checks for lists with files from many folders, where the loaded list does not say which
 * names a file's own folder has. A rename silently replaces a file that has the new name already.
 */
object SiblingNames {
    /** Whether renaming [file] to [newName] would hit another file. */
    fun isRenameTaken(file: File, newName: String): Boolean {
        val folder = file.parentFile ?: return false
        // Shared storage ignores case, so there a new case of the same name finds the file itself.
        return if (newName.equals(file.name, ignoreCase = true)) {
            newName != file.name && folder.list().orEmpty().contains(newName)
        } else {
            File(folder, newName).exists()
        }
    }

    /** The folder all of [files] are in, or null when there are several. */
    fun <T> commonFolder(files: Collection<T>, folderOf: (T) -> T?): T? =
        files.map(folderOf).distinct().singleOrNull()
}
