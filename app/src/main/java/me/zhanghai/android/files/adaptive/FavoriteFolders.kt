/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.os.Parcelable
import androidx.lifecycle.LiveData
import java8.nio.file.Path
import kotlinx.parcelize.Parcelize
import me.zhanghai.android.files.R
import me.zhanghai.android.files.home.PrivatePaths
import me.zhanghai.android.files.settings.ParcelValueSettingLiveData
import me.zhanghai.android.files.settings.SettingLiveData
import me.zhanghai.android.files.util.valueCompat

@Parcelize
data class FavoriteFolder(val path: String) : Parcelable

/** Folders the user starred; they show under Favorites in the sidebar and on Home. */
object FavoriteFolders {
    // Declared here rather than in Settings.kt so upstream edits to that file never touch it.
    private val setting: SettingLiveData<List<FavoriteFolder>> =
        ParcelValueSettingLiveData(R.string.pref_key_favorite_folders, emptyList())

    val liveData: LiveData<List<FavoriteFolder>>
        get() = setting

    fun entries(): List<FavoriteFolder> =
        setting.valueCompat.filterNot { PrivatePaths.isPrivate(it.path) }

    fun add(paths: Collection<Path>): Int {
        val current = setting.valueCompat
        val merged = FavoriteList.merge(current, paths.map { it.toString() })
        if (merged.size != current.size) {
            setting.putValue(merged)
        }
        return merged.size - current.size
    }

    fun remove(path: String) {
        setting.putValue(setting.valueCompat.filter { it.path != path })
    }
}

/** The list logic on its own, so it can be tested without Android. */
object FavoriteList {
    /** Appends the paths that are not favorites yet, once each, keeping the existing order. */
    fun merge(current: List<FavoriteFolder>, paths: Collection<String>): List<FavoriteFolder> {
        val known = current.map { it.path }.toSet()
        return current + paths.distinct().filter { it !in known }.map { FavoriteFolder(it) }
    }
}
