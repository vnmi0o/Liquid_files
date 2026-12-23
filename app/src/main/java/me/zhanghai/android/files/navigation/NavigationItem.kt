/*
 * Copyright (c) 2018 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.navigation

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import androidx.annotation.DrawableRes
import java8.nio.file.Path
import me.zhanghai.android.files.compat.getColorCompat
import me.zhanghai.android.files.compat.getDrawableCompat
import me.zhanghai.android.files.folderstyle.FolderStyles
import me.zhanghai.android.files.ui.IconTileDrawable

abstract class NavigationItem {
    abstract val id: Long

    fun getIcon(context: Context): Drawable = context.getDrawableCompat(iconRes!!)

    fun getIconOrNull(context: Context): Drawable? = iconRes?.let { context.getDrawableCompat(it) }

    fun getTileIcon(context: Context): Drawable {
        val iconRes = iconRes!!
        val folderPath = folderPath
        return IconTileDrawable(
            context,
            context.getDrawableCompat(
                folderPath?.let { FolderStyles.iconOf(it) }?.iconRes ?: iconRes
            ),
            folderPath?.let { FolderStyles.colorOf(it) }?.argb
                ?: context.getColorCompat(NavigationIconColors.colorRes(iconRes))
        )
    }

    /** The folder this row stands for, so that it can take the colour and icon chosen for it. */
    open val folderPath: Path?
        get() = null

    /** Identifies a header whose section can be folded, across app versions. */
    open val sectionKey: String?
        get() = null

    open val isHeader: Boolean
        get() = false

    /** Names a row whose place in its section the user can change. */
    open val orderKey: String?
        get() = null

    @get:DrawableRes
    protected abstract val iconRes: Int?

    abstract fun getTitle(context: Context): String

    open fun getSubtitle(context: Context): String? = null

    open fun isChecked(listener: Listener): Boolean = false

    abstract fun onClick(listener: Listener)

    open val hasLongClickAction: Boolean
        get() = false

    open fun onLongClick(listener: Listener): Boolean = false

    interface Listener {
        val currentPath: Path
        fun navigateTo(path: Path)
        fun navigateToRoot(path: Path)
        fun launchIntent(intent: Intent)
        fun closeNavigationDrawer()

        val selectedDestinationId: Int
            get() = 0

        fun selectDestination(id: Int) {}
    }
}
