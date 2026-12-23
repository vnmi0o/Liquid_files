/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.navigation

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import me.zhanghai.android.files.R
import me.zhanghai.android.files.sync.SyncRequests

/** A top-level screen (Home, Files, Recents) listed at the top of the sidebar. */
class DestinationItem(
    private val destinationId: Int,
    @StringRes private val titleRes: Int,
    @DrawableRes override val iconRes: Int?
) : NavigationItem() {
    override val id: Long = -(DESTINATION_ID_BASE + destinationId)

    /** The Files screen, where the open folder's own entry is the better thing to highlight. */
    val showsFolders: Boolean
        get() = destinationId == R.id.shellTabFiles

    override fun getTitle(context: Context): String = context.getString(titleRes)

    override fun getSubtitle(context: Context): String? {
        val requests = SyncRequests.count.value ?: 0
        return if (destinationId == R.id.shellTabSync && requests > 0) {
            context.resources.getQuantityString(R.plurals.sync_requests_waiting, requests, requests)
        } else {
            null
        }
    }

    override fun isChecked(listener: Listener): Boolean =
        listener.selectedDestinationId == destinationId

    override fun onClick(listener: Listener) {
        listener.selectDestination(destinationId)
    }

    private companion object {
        const val DESTINATION_ID_BASE = 1_000_000_000L
    }
}
