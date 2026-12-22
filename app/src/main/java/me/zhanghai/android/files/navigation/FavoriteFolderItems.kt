/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.navigation

import android.content.Context
import java8.nio.file.Path
import java8.nio.file.Paths
import me.zhanghai.android.files.R
import me.zhanghai.android.files.adaptive.FavoriteFolder
import me.zhanghai.android.files.adaptive.FavoriteFolders

/** The user's starred folders as sidebar rows. Long press removes one from Favorites. */
internal val favoriteFolderItems: List<NavigationItem>
    get() = FavoriteFolders.entries().map { FavoriteFolderItem(it) }

private class FavoriteFolderItem(private val favorite: FavoriteFolder) : NavigationItem() {
    private val path = Paths.get(favorite.path)

    override val id: Long
        get() = favorite.path.hashCode().toLong() or ID_TAG

    override val iconRes: Int
        get() = R.drawable.directory_icon_white_24dp

    override val orderKey: String
        get() = SidebarOrderSettings.favoriteFolderOrderKey(favorite.path)

    override val folderPath: Path
        get() = path

    override fun getTitle(context: Context): String =
        path.fileName?.toString() ?: favorite.path

    override fun isChecked(listener: Listener): Boolean = listener.currentPath == path

    override fun onClick(listener: Listener) {
        listener.navigateTo(path)
        listener.closeNavigationDrawer()
    }

    override val hasLongClickAction: Boolean
        get() = true

    override fun onLongClick(listener: Listener): Boolean {
        FavoriteFolders.remove(favorite.path)
        return true
    }

    private companion object {
        const val ID_TAG = 1L shl 52
    }
}
