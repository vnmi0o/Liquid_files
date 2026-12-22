/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.fileproperties

import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import java8.nio.file.Path
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.zhanghai.android.files.file.loadFileItem
import me.zhanghai.android.files.util.showToast
import java.io.IOException

/** The properties of a folder that is known by its path only, like the one being shown. */
object FolderProperties {
    fun show(path: Path, fragment: Fragment) {
        fragment.viewLifecycleOwner.lifecycleScope.launch {
            val file = try {
                withContext(Dispatchers.IO) { path.loadFileItem() }
            } catch (e: IOException) {
                fragment.showToast(e.toString())
                return@launch
            }
            if (fragment.isResumed) {
                FilePropertiesDialogFragment.show(file, fragment)
            }
        }
    }
}

/** What has been counted below a folder so far. */
class FolderContents {
    var folderCount = 0
        private set
    var fileCount = 0
        private set
    var size = 0L
        private set

    /** Folders take up next to nothing themselves, and what they report differs by storage. */
    fun add(isDirectory: Boolean, size: Long) {
        if (isDirectory) {
            ++folderCount
        } else {
            ++fileCount
            this.size += size
        }
    }
}
