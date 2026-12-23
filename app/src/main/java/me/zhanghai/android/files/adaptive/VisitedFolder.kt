/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.os.Environment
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
        @Suppress("DEPRECATION")
        val storageRoot = Environment.getExternalStorageDirectory().path
        if (!RecentFolderFilter.isListable(path.toString(), storageRoot)) {
            return
        }
        val updated = RecentList.record(
            setting.valueCompat, VisitedFolder(path.toString(), nowMillis), MAX_FOLDERS
        ) { it.path }
        setting.putValue(updated)
    }

    /**
     * Call when [path] is about to get [newName]. Both names are kept, as the change can fail and
     * folders that are not there are never listed.
     */
    fun addRenamed(path: Path, newName: String) {
        val parent = path.parent ?: return
        if (path.toUri().scheme != "file") {
            return
        }
        setting.putValue(
            VisitedFolderRename.add(
                setting.valueCompat, path.toString(), parent.resolve(newName).toString(),
                MAX_FOLDERS
            )
        )
    }

    fun entries(): List<RecentEntry> =
        setting.valueCompat.map { RecentEntry(it.path, true, it.lastVisitedMillis) }
}
