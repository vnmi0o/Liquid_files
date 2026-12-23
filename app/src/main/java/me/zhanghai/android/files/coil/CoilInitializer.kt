/*
 * Copyright (c) 2020 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.coil

import android.app.ActivityManager
import android.os.Build
import coil.Coil
import coil.ImageLoader
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.decode.SvgDecoder
import coil.memory.MemoryCache
import me.zhanghai.android.files.app.application

fun initializeCoil() {
    Coil.setImageLoader(
        ImageLoader.Builder(application)
            // The glass samples the screen into a software bitmap, which cannot draw GPU-only
            // thumbnails.
            .allowHardware(false)
            .memoryCache {
                MemoryCache.Builder(application)
                    .apply { memoryCacheBytes()?.let { maxSizeBytes(it) } }
                    .build()
            }
            .components {
                add(AppIconApplicationInfoKeyer())
                add(AppIconApplicationInfoFetcherFactory(application))
                add(AppIconPackageNameKeyer())
                add(AppIconPackageNameFetcherFactory(application))
                add(PathAttributesKeyer())
                add(PathAttributesFetcher.Factory(application))
                add(AudioCoverKeyer())
                add(AudioCoverFetcher.Factory())
                add(
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        ImageDecoderDecoder.Factory()
                    } else {
                        GifDecoder.Factory()
                    }
                )
                add(SvgDecoder.Factory(false))
            }
            .build()
    )
}

/**
 * Coil's default is a share of the Java heap, a few screens of tiles. Since Android 8 bitmaps are
 * not in that heap, so the device's memory is what counts. Null keeps the default.
 */
private fun memoryCacheBytes(): Int? {
    val activityManager = application.getSystemService(ActivityManager::class.java)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || activityManager == null ||
        activityManager.isLowRamDevice) {
        return null
    }
    val totalBytes = ActivityManager.MemoryInfo().also { activityManager.getMemoryInfo(it) }.totalMem
    return (totalBytes / 40).coerceIn(64L * 1024 * 1024, 192L * 1024 * 1024).toInt()
}
