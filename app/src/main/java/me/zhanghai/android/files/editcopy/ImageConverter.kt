/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.editcopy

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.Matrix
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import java8.nio.file.Path
import java.io.File
import java.io.IOException

/** [format] null keeps the format of each file; [maxSide] 0 keeps its size. */
data class ImageConvertOptions(val format: ImageFormat?, val maxSide: Int, val quality: Int)

/** @param isSizeKept whether a smaller size was wanted but the picture was no larger already. */
class ConvertedImage(
    val path: Path,
    val width: Int,
    val height: Int,
    val isSizeKept: Boolean
)

object ImageConverter {
    // BitmapFactory leaves these as stored; other formats are shown without their EXIF rotation.
    private val ORIENTED_TYPES = setOf("image/jpeg", "image/webp", "image/heic", "image/heif")

    private val DATE_TAGS = listOf(
        ExifInterface.TAG_DATETIME,
        ExifInterface.TAG_DATETIME_ORIGINAL,
        ExifInterface.TAG_DATETIME_DIGITIZED,
        ExifInterface.TAG_OFFSET_TIME,
        ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
        ExifInterface.TAG_OFFSET_TIME_DIGITIZED,
        ExifInterface.TAG_SUBSEC_TIME,
        ExifInterface.TAG_SUBSEC_TIME_ORIGINAL,
        ExifInterface.TAG_SUBSEC_TIME_DIGITIZED
    )

    /**
     * Saves a converted copy beside [source] and returns it. Of the metadata only the dates are
     * kept, so no location.
     */
    @Throws(IOException::class)
    fun convert(
        source: Path,
        options: ImageConvertOptions,
        work: File,
        checkCancelled: () -> Unit
    ): ConvertedImage {
        val local = File(work, "source")
        source.copyToLocalFile(local, checkCancelled)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(local.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IOException("Cannot read the picture")
        }
        val mimeType = bounds.outMimeType.orEmpty()
        val format = options.format ?: ImageFormat.of(mimeType) ?: ImageFormat.JPEG
        val exif = try {
            ExifInterface(local)
        } catch (e: IOException) {
            e.printStackTrace()
            null
        }
        checkCancelled()
        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize =
                ImageSizes.sampleSize(bounds.outWidth, bounds.outHeight, options.maxSide)
            inPreferredConfig = Bitmap.Config.ARGB_8888
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
            }
        }
        var bitmap = BitmapFactory.decodeFile(local.path, decodeOptions)
            ?: throw IOException("Cannot read the picture")
        checkCancelled()
        bitmap = transform(bitmap, exif?.takeIf { mimeType in ORIENTED_TYPES }, options.maxSide)
        if (format == ImageFormat.JPEG && bitmap.hasAlpha()) {
            bitmap = flatten(bitmap)
        }
        checkCancelled()
        val encoded = File(work, "encoded")
        encoded.outputStream().use {
            if (!bitmap.compress(format.compressFormat, options.quality, it)) {
                throw IOException("Cannot write the picture")
            }
        }
        val width = bitmap.width
        val height = bitmap.height
        bitmap.recycle()
        val result = if (exif != null) copyDates(exif, encoded, File(work, "dated")) else encoded
        val name = format.fileName(source.fileName.toString(), mimeType)
        val path = result.saveAsNewFile(source.parent, name, checkCancelled)
        return ConvertedImage(
            path, width, height,
            ImageSizes.isAlreadyWithin(bounds.outWidth, bounds.outHeight, options.maxSide)
        )
    }

    /** Scales down and turns the right way up in one step. */
    private fun transform(bitmap: Bitmap, exif: ExifInterface?, maxSide: Int): Bitmap {
        val (width, height) = ImageSizes.fit(bitmap.width, bitmap.height, maxSide)
        val matrix = Matrix()
        matrix.setScale(width / bitmap.width.toFloat(), height / bitmap.height.toFloat())
        if (exif != null) {
            if (exif.isFlipped) {
                matrix.postScale(-1f, 1f)
            }
            matrix.postRotate(exif.rotationDegrees.toFloat())
        }
        if (matrix.isIdentity) {
            return bitmap
        }
        val result = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (result !== bitmap) {
            bitmap.recycle()
        }
        return result
    }

    /** JPEG has no transparency, so what is see-through goes on white. */
    private fun flatten(bitmap: Bitmap): Bitmap {
        val result = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        Canvas(result).apply {
            drawColor(Color.WHITE)
            drawBitmap(bitmap, 0f, 0f, null)
        }
        bitmap.recycle()
        return result
    }

    private val ImageFormat.compressFormat: Bitmap.CompressFormat
        get() = when (this) {
            ImageFormat.JPEG -> Bitmap.CompressFormat.JPEG
            ImageFormat.PNG -> Bitmap.CompressFormat.PNG
            ImageFormat.WEBP -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
        }

    /** Returns the file with the dates, or [image] as it is when there are none to add. */
    private fun copyDates(source: ExifInterface, image: File, dated: File): File {
        val dates = DATE_TAGS.mapNotNull { tag -> source.getAttribute(tag)?.let { tag to it } }
        if (dates.isEmpty()) {
            return image
        }
        return try {
            image.copyTo(dated, true)
            val exif = ExifInterface(dated)
            dates.forEach { (tag, value) -> exif.setAttribute(tag, value) }
            exif.saveAttributes()
            dated
        } catch (e: IOException) {
            e.printStackTrace()
            image
        }
    }
}
