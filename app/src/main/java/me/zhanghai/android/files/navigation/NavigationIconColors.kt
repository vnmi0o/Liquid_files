/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.navigation

import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import me.zhanghai.android.files.R

/**
 * One calm colour per kind of place. Pictures, movies, music and documents share the hue the same
 * kinds of file have on Home.
 */
object NavigationIconColors {
    @ColorRes
    fun colorRes(@DrawableRes iconRes: Int): Int =
        when (iconRes) {
            R.drawable.home_icon_white_24dp -> R.color.tile_indigo
            R.drawable.directory_icon_white_24dp -> R.color.tile_blue
            R.drawable.recents_icon_white_24dp -> R.color.tile_amber
            R.drawable.sync_icon_white_24dp -> R.color.tile_green
            R.drawable.camera_icon_white_24dp -> R.color.tile_red
            R.drawable.document_icon_white_24dp -> R.color.tile_green
            R.drawable.download_icon_white_24dp -> R.color.tile_teal
            R.drawable.video_icon_white_24dp -> R.color.tile_purple
            R.drawable.audio_icon_white_24dp -> R.color.tile_pink
            R.drawable.image_icon_white_24dp -> R.color.tile_orange
            R.drawable.alarm_icon_white_24dp -> R.color.tile_amber
            R.drawable.notification_icon_white_24dp -> R.color.tile_red
            R.drawable.podcast_icon_white_24dp -> R.color.tile_purple
            R.drawable.ringtone_icon_white_24dp -> R.color.tile_pink
            R.drawable.device_icon_white_24dp -> R.color.tile_indigo
            R.drawable.sd_card_icon_white_24dp -> R.color.tile_green
            R.drawable.computer_icon_white_24dp -> R.color.tile_teal
            else -> R.color.tile_grey
        }
}
