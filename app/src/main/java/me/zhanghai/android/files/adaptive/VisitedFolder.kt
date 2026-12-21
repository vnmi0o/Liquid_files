/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.os.Parcelable
import java8.nio.file.Path
import kotlinx.parcelize.Parcelize
import me.zhanghai.android.files.R
import me.zhanghai.android.files.settings.ParcelValueSettingLiveData
import me.zhanghai.android.files.settings.SettingLiveData
import me.zhanghai.android.files.util.valueCompat

@Parcelize
data class VisitedFolder(val path: String, val lastVisitedMillis: Long) : Parcelable

object VisitedFolders {
    private const val MAX_FOLDERS = 50

    // Declared here rather than in Settings.kt so upstream edits to that file never touch it.
    private val setting: SettingLiveData<List<VisitedFolder>> =
        ParcelValueSettingLiveData(R.string.pref_key_visited_folders, emptyList())

    fun record(path: Path, nowMillis: Long = System.currentTimeMillis()) {
        if (path.toUri().scheme != "file") {
            return
        }
        val updated = RecentList.record(
            setting.valueCompat, VisitedFolder(path.toString(), nowMillis), MAX_FOLDERS
        ) { it.path }
        setting.putValue(updated)
    }

    fun entries(): List<RecentEntry> =
        setting.valueCompat.map { RecentEntry(it.path, true, it.lastVisitedMillis) }
}
