/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.navigation

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes

/** A top-level screen (Home, Files, Recents) listed at the top of the sidebar. */
class DestinationItem(
    private val destinationId: Int,
    @StringRes private val titleRes: Int,
    @DrawableRes override val iconRes: Int?
) : NavigationItem() {
    override val id: Long = -(DESTINATION_ID_BASE + destinationId)

    override fun getTitle(context: Context): String = context.getString(titleRes)

    override fun isChecked(listener: Listener): Boolean =
        listener.selectedDestinationId == destinationId

    override fun onClick(listener: Listener) {
        listener.selectDestination(destinationId)
    }

    private companion object {
        const val DESTINATION_ID_BASE = 1_000_000_000L
    }
}
