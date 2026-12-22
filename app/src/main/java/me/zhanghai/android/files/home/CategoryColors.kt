/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import android.content.Context
import androidx.annotation.ColorRes
import androidx.core.content.ContextCompat
import me.zhanghai.android.files.R

/** The one place that decides which colour a kind of file gets, on Home and in every list. */
object CategoryColors {
    @ColorRes
    fun colorRes(category: StorageCategory): Int =
        when (category) {
            StorageCategory.IMAGES -> R.color.ios_accent_orange
            StorageCategory.VIDEOS -> R.color.ios_accent_purple
            StorageCategory.AUDIO -> R.color.ios_accent_pink
            StorageCategory.DOCUMENTS -> R.color.ios_accent_green
            StorageCategory.INSTALLERS -> R.color.lf_category_installers
            StorageCategory.ARCHIVES -> R.color.ios_accent_teal
            StorageCategory.APPS -> R.color.ios_category_apps
            StorageCategory.OTHER -> R.color.ios_category_other
        }

    /** The colour for a file of this MIME type, or null when it has no category. */
    @ColorRes
    fun colorResForMime(mimeType: String?): Int? =
        CategoryClassifier.classify(mimeType)?.let { colorRes(it) }

    fun colorForMime(context: Context, mimeType: String?): Int? =
        colorResForMime(mimeType)?.let { ContextCompat.getColor(context, it) }
}
