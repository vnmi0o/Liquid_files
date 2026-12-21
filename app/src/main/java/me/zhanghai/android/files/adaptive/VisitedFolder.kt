/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.os.Parcelable
import java8.nio.file.Path
import kotlinx.parcelize.Parcelize
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.util.valueCompat

@Parcelize
data class VisitedFolder(val path: String, val lastVisitedMillis: Long) : Parcelable

object VisitedFolders {
    private const val MAX_FOLDERS = 50

    fun record(path: Path, nowMillis: Long = System.currentTimeMillis()) {
        if (path.toUri().scheme != "file") {
            return
        }
        val updated = RecentList.record(
            Settings.VISITED_FOLDERS.valueCompat, VisitedFolder(path.toString(), nowMillis),
            MAX_FOLDERS
        ) { it.path }
        Settings.VISITED_FOLDERS.putValue(updated)
    }

    fun entries(): List<RecentEntry> =
        Settings.VISITED_FOLDERS.valueCompat.map { RecentEntry(it.path, true, it.lastVisitedMillis) }
}
