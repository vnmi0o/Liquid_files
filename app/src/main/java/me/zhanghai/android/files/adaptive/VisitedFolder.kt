/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.os.Environment
import android.os.Parcelable
import androidx.core.content.edit
import java8.nio.file.Path
import kotlinx.parcelize.Parcelize
import me.zhanghai.android.files.R
import me.zhanghai.android.files.app.application
import me.zhanghai.android.files.app.defaultSharedPreferences
import me.zhanghai.android.files.compat.PreferenceManagerCompat
import me.zhanghai.android.files.settings.ParcelValueSettingLiveData
import me.zhanghai.android.files.settings.SettingLiveData
import me.zhanghai.android.files.util.valueCompat

@Parcelize
data class VisitedFolder(val path: String, val lastVisitedMillis: Long) : Parcelable

object VisitedFolders {
    private const val MAX_FOLDERS = 50

    // Its own preferences file, which the backup rules exclude by name.
    private const val PREFERENCES_SUFFIX = "visited_folders"

    // Declared here rather than in Settings.kt so upstream edits to that file never touch it.
    private val setting: SettingLiveData<List<VisitedFolder>> = run {
        // Has to happen before the value is first read.
        moveFromDefaultPreferences()
        ParcelValueSettingLiveData(
            PREFERENCES_SUFFIX, R.string.pref_key_visited_folders, null, emptyList()
        )
    }

    private fun moveFromDefaultPreferences() {
        val key = application.getString(R.string.pref_key_visited_folders)
        val value = defaultSharedPreferences.getString(key, null) ?: return
        val preferences = application.getSharedPreferences(
            "${PreferenceManagerCompat.getDefaultSharedPreferencesName(application)
            }_$PREFERENCES_SUFFIX", PreferenceManagerCompat.defaultSharedPreferencesMode
        )
        // A restored backup can bring the old entry back; what is already here is newer.
        if (!preferences.contains(key)) {
            preferences.edit { putString(key, value) }
        }
        defaultSharedPreferences.edit { remove(key) }
    }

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
