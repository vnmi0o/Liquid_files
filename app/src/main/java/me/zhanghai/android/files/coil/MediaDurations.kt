/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.coil

import android.util.LruCache
import java8.nio.file.Path
import java8.nio.file.attribute.BasicFileAttributes
import me.zhanghai.android.files.file.lastModifiedInstant

/** Lengths of videos, noted while their thumbnail is read so that no file is opened twice. */
object MediaDurations {
    // Outlives the thumbnails in the memory cache, which come back without being read again.
    private val durations = LruCache<String, Long>(4096)

    fun put(path: Path, attributes: BasicFileAttributes, durationMillis: Long) {
        durations.put(key(path, attributes), durationMillis)
    }

    /** Null while unknown. */
    fun get(path: Path, attributes: BasicFileAttributes): Long? =
        durations.get(key(path, attributes))

    private fun key(path: Path, attributes: BasicFileAttributes): String =
        "$path:${attributes.lastModifiedInstant.toEpochMilli()}"
}
