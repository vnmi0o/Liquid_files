/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

/**
 * Albums hidden behind a password in the Honor gallery. It moves their files into
 * Pictures/hiddenAlbum and renames them *.hnhgp. These never appear in the app, whatever the
 * "show hidden files" setting says.
 */
object PrivatePaths {
    private const val DIRECTORY = "/Pictures/hiddenAlbum"
    private const val EXTENSION = ".hnhgp"

    fun isPrivate(path: String): Boolean =
        path.endsWith(EXTENSION, ignoreCase = true) ||
            path.endsWith(DIRECTORY, ignoreCase = true) ||
            path.contains("$DIRECTORY/", ignoreCase = true)

    /** The same rule for a MediaStore query, so private rows never fill a limited result. */
    fun sqlExclusion(pathColumn: String): String =
        "$pathColumn NOT LIKE '%$DIRECTORY/%' AND $pathColumn NOT LIKE '%$EXTENSION'"
}
