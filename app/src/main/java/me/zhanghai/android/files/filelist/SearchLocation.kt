/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

/** The line under a search result that says which folder it is in. */
object SearchLocation {
    /**
     * The path of [parent] below the searched folder [root], or [rootName] for a result directly
     * in it.
     */
    fun label(parent: String, root: String, rootName: String): String {
        if (parent == root) {
            return rootName
        }
        val prefix = root.trimEnd('/') + "/"
        if (!parent.startsWith(prefix)) {
            return parent
        }
        val relative = parent.substring(prefix.length)
        // A subfolder named like the searched folder must not read as that folder itself.
        return if (relative == rootName) "$rootName/$relative" else relative
    }
}
