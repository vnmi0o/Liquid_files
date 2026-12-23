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
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * The thumbnail that Android already keeps for a photo or video. It is there at once, where
 * decoding the whole file again takes long enough to see while scrolling.
 */
@RequiresApi(Build.VERSION_CODES.Q)
object MediaStoreThumbnail {
    class Result(val bitmap: Bitmap, val durationMillis: Long?)

    // Not PNG or GIF: the stored pictures are JPEG, without see-through parts or movement.
    private val PHOTO_TYPES = setOf("image/jpeg", "image/heic", "image/heif")

    private const val MAX_ASPECT_RATIO = 4f
    private const val UNKNOWN_ASPECT_RATIO = 2f
    private const val MAX_UPSCALE = 2f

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
            val columns = arrayOf(
                MediaStore.MediaColumns._ID, MediaStore.MediaColumns.WIDTH,
                MediaStore.MediaColumns.HEIGHT
            ) + if (isVideo) arrayOf(MediaStore.MediaColumns.DURATION) else emptyArray<String>()
            resolver.query(
                collection, columns, "${MediaStore.MediaColumns.DATA} = ?", arrayOf(file), null,
                signal
            )?.use { cursor ->
                if (!cursor.moveToFirst()) {
                    return null
                }
                val uri = ContentUris.withAppendedId(collection, cursor.getLong(0))
                val sourceWidth = cursor.getInt(1)
                val sourceHeight = cursor.getInt(2)
                val duration = if (isVideo && !cursor.isNull(3)) cursor.getLong(3) else null
                // loadThumbnail() samples by the larger of the two ratios, so asking for the
                // tile's own size gives less than the tile, which the memory cache then refuses
                // every time the tile comes back.
                val aspectRatio = if (sourceWidth > 0 && sourceHeight > 0) {
                    (max(sourceWidth, sourceHeight).toFloat() / min(sourceWidth, sourceHeight))
                        .coerceAtMost(MAX_ASPECT_RATIO)
                } else {
                    UNKNOWN_ASPECT_RATIO
                }
                val side = ceil(max(width, height) * aspectRatio).toInt()
                val thumbnail = resolver.loadThumbnail(uri, Size(side, side), signal)
                Result(thumbnail.resizedToFill(width, height) ?: return null, duration)
            }
        } catch (e: Exception) {
            // Such as a file that is still being written; it is then read the long way.
            e.printStackTrace()
            null
        }

    /** Null if the picture is too small, and the file has to be read instead. */
    private fun Bitmap.resizedToFill(width: Int, height: Int): Bitmap? {
        val scale = max(width.toFloat() / this.width, height.toFloat() / this.height)
        if (scale > MAX_UPSCALE) {
            return null
        }
        if (scale in 0.9f..1f) {
            return this
        }
        return Bitmap.createScaledBitmap(
            this, ceil(this.width * scale).toInt(), ceil(this.height * scale).toInt(), true
        )
    }
}
