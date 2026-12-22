/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.openwith

import androidx.annotation.StringRes
import me.zhanghai.android.files.R
import me.zhanghai.android.files.home.CategoryClassifier
import me.zhanghai.android.files.home.StorageCategory

/**
 * A kind of file that can have its own default app.
 *
 * @param queryTypes the MIME types whose apps are offered for it.
 */
enum class OpenWithCategory(@StringRes val keyRes: Int, val queryTypes: List<String>) {
    AUDIO(R.string.pref_key_open_with_audio, listOf("audio/*")),
    VIDEO(R.string.pref_key_open_with_video, listOf("video/*")),
    IMAGE(R.string.pref_key_open_with_image, listOf("image/*")),
    DOCUMENT(
        R.string.pref_key_open_with_document,
        listOf(
            "application/pdf", "text/plain", "application/msword",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.ms-excel",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.ms-powerpoint",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "application/vnd.oasis.opendocument.text", "application/rtf", "application/epub+zip"
        )
    );

    companion object {
        fun of(mimeType: String?): OpenWithCategory? =
            when (CategoryClassifier.classify(mimeType)) {
                StorageCategory.AUDIO -> AUDIO
                StorageCategory.VIDEOS -> VIDEO
                StorageCategory.IMAGES -> IMAGE
                StorageCategory.DOCUMENTS -> DOCUMENT
                else -> null
            }
    }
}
