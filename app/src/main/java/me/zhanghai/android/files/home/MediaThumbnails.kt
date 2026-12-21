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
import me.zhanghai.android.files.file.MimeType
import me.zhanghai.android.files.file.isImage
import me.zhanghai.android.files.file.isVideo
import java.io.File

/** Shows the picture or a video frame of a local file; hidden for every other type. */
fun ImageView.loadMediaThumbnail(path: String, mimeType: MimeType, onShown: () -> Unit = {}) {
    dispose()
    setImageDrawable(null)
    val isVideo = mimeType.isVideo
    isVisible = isVideo || mimeType.isImage
    if (!isVisible) {
        return
    }
    load(File(path)) {
        if (isVideo) {
            decoderFactory(VideoFrameDecoder.Factory())
            videoFramePercent(1.0 / 3)
        }
        listener(onSuccess = { _, _ -> onShown() })
    }
}
