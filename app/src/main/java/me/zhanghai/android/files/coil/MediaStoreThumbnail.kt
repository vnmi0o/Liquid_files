/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.coil

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.CancellationSignal
import android.provider.MediaStore
import android.util.Size
import androidx.annotation.RequiresApi
import me.zhanghai.android.files.file.MimeType
import me.zhanghai.android.files.file.isVideo

/**
 * The thumbnail that Android already keeps for a photo or video. It is there at once, where
 * decoding the whole file again takes long enough to see while scrolling.
 */
@RequiresApi(Build.VERSION_CODES.Q)
object MediaStoreThumbnail {
    class Result(val bitmap: Bitmap, val durationMillis: Long?)

    // Not PNG or GIF: the stored pictures are JPEG, without see-through parts or movement.
    private val PHOTO_TYPES = setOf("image/jpeg", "image/heic", "image/heif")

    fun isSupported(mimeType: MimeType): Boolean =
        mimeType.isVideo || mimeType.value in PHOTO_TYPES

    /** Null for a file that the media database does not list, or cannot make a picture of. */
    fun load(
        context: Context,
        file: String,
        isVideo: Boolean,
        width: Int,
        height: Int,
        signal: CancellationSignal
    ): Result? =
        try {
            val resolver = context.contentResolver
            val collection = if (isVideo) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            }
            val columns = if (isVideo) {
                arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DURATION)
            } else {
                arrayOf(MediaStore.MediaColumns._ID)
            }
            resolver.query(
                collection, columns, "${MediaStore.MediaColumns.DATA} = ?", arrayOf(file), null,
                signal
            )?.use { cursor ->
                if (!cursor.moveToFirst()) {
                    return null
                }
                val uri = ContentUris.withAppendedId(collection, cursor.getLong(0))
                val duration = if (isVideo && !cursor.isNull(1)) cursor.getLong(1) else null
                Result(resolver.loadThumbnail(uri, Size(width, height), signal), duration)
            }
        } catch (e: Exception) {
            // Such as a file that is still being written; it is then read the long way.
            e.printStackTrace()
            null
        }
}
