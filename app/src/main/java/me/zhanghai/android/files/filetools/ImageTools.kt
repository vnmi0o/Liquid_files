/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filetools

import android.app.ActivityManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.Matrix
import android.graphics.Paint
import android.os.Build
import android.os.Parcelable
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import java8.nio.file.Path
import java8.nio.file.Paths
import kotlinx.parcelize.Parcelize
import me.zhanghai.android.files.app.application
import me.zhanghai.android.files.provider.common.newInputStream
import java.io.BufferedInputStream
import java.io.IOException
import kotlin.math.max
import kotlin.math.sqrt

/**
 * A photo of a page: where the page is in it, as in [ScanMath] or empty while that is not known, and
 * how it is cleaned up.
 */
@Parcelize
data class ScanPage(
    val file: String,
    val corners: List<Float>,
    val look: ScanLook
) : Parcelable

/** The system decodes to nothing both when a picture is damaged and when memory runs out. */
class UndecodablePictureException(message: String) : IOException(message)

object ImageTools {
    private const val DETECT_SIDE = 1000
    private const val LARGE_SIDE = 4000
    private const val SMALLEST_SIDE = 1000

    // Sharper than any printer needs for a page; a 50 megapixel photo would take 400 MB.
    private const val MAX_SCAN_PIXELS = 24_000_000L

    // The photo and the page made of it, with some room.
    private const val BYTES_PER_PIXEL = 10

    /** The picture the right way up, no longer than [maxSide] unless that is 0. */
    @Throws(IOException::class)
    fun load(path: Path, maxSide: Int, maxPixels: Long = Long.MAX_VALUE): Bitmap {
        val (storedWidth, storedHeight) = readSize(path)
        val options = BitmapFactory.Options().apply {
            inSampleSize =
                ImageMath.boundedSampleSize(storedWidth, storedHeight, maxSide, maxPixels)
            inPreferredConfig = Bitmap.Config.ARGB_8888
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
            }
        }
        val decoded = path.newInputStream()
            .use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw UndecodablePictureException(
                "Cannot read ${path.fileName} ($storedWidth x $storedHeight)"
            )
        val matrix = Matrix()
        val (width, height) = ImageMath.fit(decoded.width, decoded.height, maxSide)
        matrix.setScale(width / decoded.width.toFloat(), height / decoded.height.toFloat())
        try {
            val exif = path.newInputStream().use { ExifInterface(BufferedInputStream(it)) }
            if (exif.isFlipped) {
                matrix.postScale(-1f, 1f)
            }
            matrix.postRotate(exif.rotationDegrees.toFloat())
        } catch (e: IOException) {
            // Not every format has any.
            e.printStackTrace()
        }
        if (matrix.isIdentity) {
            return decoded
        }
        val upright = try {
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        } catch (e: OutOfMemoryError) {
            decoded.recycle()
            throw e
        }
        if (upright !== decoded) {
            decoded.recycle()
        }
        return upright
    }

    private fun readSize(path: Path): Pair<Int, Int> {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        path.newInputStream().use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IOException("Cannot read ${path.fileName}")
        }
        return bounds.outWidth to bounds.outHeight
    }

    /** Puts what is see-through on white, as a page is. */
    fun flatten(bitmap: Bitmap): Bitmap {
        if (!bitmap.hasAlpha()) {
            return bitmap
        }
        try {
            val flat = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
            Canvas(flat).apply {
                drawColor(Color.WHITE)
                drawBitmap(bitmap, 0f, 0f, null)
            }
            return flat
        } finally {
            bitmap.recycle()
        }
    }

    /** Where the page is in [photo], or a frame to start from. */
    fun findCorners(photo: Bitmap): List<Float> = detect(photo) ?: ScanMath.DEFAULT_CORNERS

    /** Where the page is in the photo at [path], or all of it so that nothing is cut off unseen. */
    fun findPage(path: Path): List<Float> =
        try {
            val photo = load(path, DETECT_SIDE)
            try {
                detect(photo)
            } finally {
                photo.recycle()
            }
        } catch (e: Exception) {
            Log.e(FILE_TOOLS_TAG, "Finding the edges failed", e)
            null
        } catch (e: OutOfMemoryError) {
            Log.e(FILE_TOOLS_TAG, "Finding the edges failed", e)
            null
        } ?: ScanMath.WHOLE_PHOTO

    private fun detect(photo: Bitmap): List<Float>? {
        val (width, height) = ImageMath.fit(photo.width, photo.height, DETECT_SIDE)
        val small = Bitmap.createScaledBitmap(photo, width, height, true)
        val pixels = IntArray(width * height)
        small.getPixels(pixels, 0, width, 0, 0, width, height)
        if (small !== photo) {
            small.recycle()
        }
        return PageDetector.detect(pixels, width, height)
    }

    /** The straightened and cleaned page; [maxSide] 0 is no limit but [MAX_SCAN_PIXELS]. */
    @Throws(IOException::class)
    fun renderPage(page: ScanPage, paperRatio: Float?, maxSide: Int): Bitmap {
        // The page is only a part of the photo, so that needs more pixels.
        val photo = load(
            Paths.get(page.file), if (maxSide > 0) maxSide * 3 / 2 else 0, MAX_SCAN_PIXELS
        )
        val result = try {
            val corners = page.corners.ifEmpty { detect(photo) ?: ScanMath.WHOLE_PHOTO }
            straighten(photo, corners, paperRatio, maxSide)
        } finally {
            photo.recycle()
        }
        if (page.look != ScanLook.ORIGINAL) {
            clean(result, page.look)
        }
        return result
    }

    private fun straighten(
        photo: Bitmap,
        corners: List<Float>,
        paperRatio: Float?,
        maxSide: Int
    ): Bitmap {
        val (width, height) =
            ScanMath.outputSize(corners, photo.width, photo.height, paperRatio, maxSide)
        val source = FloatArray(8) {
            corners[it] * if (it % 2 == 0) photo.width else photo.height
        }
        val target = floatArrayOf(
            0f, 0f, width.toFloat(), 0f, width.toFloat(), height.toFloat(), 0f, height.toFloat()
        )
        val matrix = Matrix()
        if (!matrix.setPolyToPoly(source, 0, target, 0, 4)) {
            throw IOException("Cannot straighten the page")
        }
        val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(result).apply {
            drawColor(Color.WHITE)
            drawBitmap(photo, matrix, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        }
        result.setHasAlpha(false)
        return result
    }

    private fun clean(bitmap: Bitmap, look: ScanLook) {
        val width = bitmap.width
        val shade = PaperShade.measure(width, bitmap.height) { y, row ->
            bitmap.getPixels(row, 0, width, 0, y, width, 1)
        }
        val pixels = IntArray(width)
        val paper = FloatArray(width)
        for (y in 0 until bitmap.height) {
            bitmap.getPixels(pixels, 0, width, 0, y, width, 1)
            shade.readRow(y, paper)
            ScanTone.apply(look, pixels, paper)
            bitmap.setPixels(pixels, 0, width, 0, y, width, 1)
        }
    }

    /**
     * Runs [block] with [maxSide], or with a smaller one when the picture at [path] would not fit
     * into memory, which [onReduced] is told.
     */
    @Throws(IOException::class)
    fun <T> withMemory(
        path: Path,
        maxSide: Int,
        onReduced: () -> Unit,
        block: (Int) -> T
    ): T {
        var side = maxSide
        if (side == 0) {
            val (width, height) = readSize(path)
            val affordable = affordableSide(width, height)
            if (affordable < max(width, height)) {
                side = affordable
                onReduced()
            }
        }
        while (true) {
            try {
                return block(side)
            } catch (e: OutOfMemoryError) {
                side = smallerSide(side, e) ?: throw IOException("Not enough memory", e)
            } catch (e: UndecodablePictureException) {
                side = smallerSide(side, e) ?: throw e
            }
            onReduced()
        }
    }

    private fun smallerSide(side: Int, error: Throwable): Int? {
        Log.w(FILE_TOOLS_TAG, "A picture failed with side $side", error)
        return (if (side == 0) LARGE_SIDE else side / 2).takeIf { it >= SMALLEST_SIDE }
    }

    /** Android ends an app that takes too much rather than refusing it the memory. */
    private fun affordableSide(width: Int, height: Int): Int {
        val memory = ActivityManager.MemoryInfo()
        ContextCompat.getSystemService(application, ActivityManager::class.java)!!
            .getMemoryInfo(memory)
        val pixels = (memory.availMem - memory.threshold).coerceAtLeast(0) / BYTES_PER_PIXEL
        val share = sqrt(pixels / (width.toDouble() * height))
        return (max(width, height) * share).toLong().coerceIn(SMALLEST_SIDE.toLong(), 100_000L)
            .toInt()
    }
}
