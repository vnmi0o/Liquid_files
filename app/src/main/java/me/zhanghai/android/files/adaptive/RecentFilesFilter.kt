/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import me.zhanghai.android.files.home.HiddenPaths

object RecentFilesFilter {
    /** Hides dot-files and folders (including trashed media) and other apps' private storage. */
    fun isUserVisible(path: String): Boolean = !HiddenPaths.isHidden(path)
}
