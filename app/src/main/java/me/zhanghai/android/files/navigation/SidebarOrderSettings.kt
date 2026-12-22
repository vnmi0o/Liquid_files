/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.navigation

import android.os.Parcelable
import androidx.lifecycle.LiveData
import kotlinx.parcelize.Parcelize
import me.zhanghai.android.files.R
import me.zhanghai.android.files.settings.ParcelValueSettingLiveData
import me.zhanghai.android.files.settings.SettingLiveData
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.util.valueCompat

@Parcelize
data class SidebarOrderValue(val sections: List<String>, val favorites: List<String>) : Parcelable

/**
 * Where the sidebar order is kept. Pinned folders have no entry here: their order is the order of
 * upstream's bookmark list, which its settings screen edits too.
 */
object SidebarOrderSettings {
    private val setting: SettingLiveData<SidebarOrderValue> = ParcelValueSettingLiveData(
        R.string.pref_key_sidebar_order, SidebarOrderValue(emptyList(), emptyList())
    )

    val liveData: LiveData<SidebarOrderValue>
        get() = setting

    val sections: List<SidebarSection>
        get() = SidebarOrder.sections(setting.valueCompat.sections)

    val favorites: List<String>
        get() = setting.valueCompat.favorites

    fun saveSections(sections: List<SidebarSection>) {
        setting.putValue(setting.valueCompat.copy(sections = sections.map { it.name }))
    }

    fun saveFavorites(visibleKeys: List<String>) {
        val value = setting.valueCompat
        setting.putValue(
            value.copy(favorites = SidebarOrder.merge(value.favorites, visibleKeys))
        )
    }

    fun savePinned(visibleKeys: List<String>) {
        val bookmarks = Settings.BOOKMARK_DIRECTORIES.valueCompat
        Settings.BOOKMARK_DIRECTORIES.putValue(
            SidebarOrder.sort(visibleKeys, bookmarks) { pinnedOrderKey(it.id) }
        )
    }

    fun favoriteFolderOrderKey(path: String): String = "fav:$path"

    fun standardDirectoryOrderKey(relativePath: String): String = "std:$relativePath"

    fun pinnedOrderKey(id: Long): String = "pin:$id"
}
