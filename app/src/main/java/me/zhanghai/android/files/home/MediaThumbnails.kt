/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import android.widget.ImageView
import androidx.core.view.isVisible
import coil.decode.VideoFrameDecoder
import coil.dispose
import coil.load
import coil.request.videoFramePercent
import me.zhanghai.android.files.coil.AudioCover
import me.zhanghai.android.files.file.MimeType
import me.zhanghai.android.files.file.isAudio
import me.zhanghai.android.files.file.isImage
import me.zhanghai.android.files.file.isVideo
import java.io.File

/**
 * Shows the picture, video frame or album art of a local file; hidden for every other type. Stays
 * empty when there is nothing to show, so an icon underneath remains visible.
 */
fun ImageView.loadMediaThumbnail(path: String, mimeType: MimeType, onShown: () -> Unit = {}) {
    dispose()
    setImageDrawable(null)
    val isVideo = mimeType.isVideo
    val isAudio = mimeType.isAudio
    isVisible = isVideo || isAudio || mimeType.isImage
    if (!isVisible) {
        return
    }
    val file = File(path)
    load(if (isAudio) AudioCover(file) else file) {
        if (isVideo) {
            decoderFactory(VideoFrameDecoder.Factory())
            videoFramePercent(1.0 / 3)
        }
        listener(onSuccess = { _, _ -> onShown() })
    }
}
