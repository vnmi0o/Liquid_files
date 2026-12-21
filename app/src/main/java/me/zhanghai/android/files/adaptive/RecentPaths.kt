/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

object RecentPaths {
    fun name(path: String): String = path.trimEnd('/').substringAfterLast('/')

    /**
     * Name of the folder that contains [path], or [storageLabel] when that folder is the storage
     * root (whose own name, such as "0", means nothing to the user). Empty at the very top.
     */
    fun parentLabel(path: String, storageRoot: String, storageLabel: String): String {
        val parent = path.trimEnd('/').substringBeforeLast('/', "")
        return if (parent == storageRoot) storageLabel else parent.substringAfterLast('/')
    }
}
