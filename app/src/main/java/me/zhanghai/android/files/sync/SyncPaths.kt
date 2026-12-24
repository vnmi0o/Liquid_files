/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.sync

import android.os.Environment

/** Paths in the shared storage leave out its root, which would push the folder off the row. */
internal fun shortPath(path: String): String {
    @Suppress("DEPRECATION")
    val storage = Environment.getExternalStorageDirectory().path
    return path.removePrefix("$storage/")
}
