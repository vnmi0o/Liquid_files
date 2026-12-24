/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filetools

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class PageSize(val width: Float, val height: Float) {
    /** The page takes the shape of the picture. */
    FIT(0f, 0f),
    A4(595.28f, 841.89f),
    LETTER(612f, 792f);

    val ratio: Float?
        get() = if (this == FIT) null else height / width
}

/** Page and picture in points, from the bottom left as in PDF. */
class PagePlacement(
    val pageWidth: Float,
    val pageHeight: Float,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float
)

object ImageMath {
    private const val LONG_SIDE = 841.89f
    private const val SHORT_SIDE = 595.28f
    private const val MAX_PAGE_SIDE = 14400f

    fun place(imageWidth: Int, imageHeight: Int, size: PageSize): PagePlacement {
        val longer = max(imageWidth, imageHeight).toFloat()
        val shorter = min(imageWidth, imageHeight).toFloat()
        if (size == PageSize.FIT) {
            // A long screenshot stays as wide as a sheet of paper.
            val scale = if (longer > 2 * shorter) {
                min(SHORT_SIDE / shorter, MAX_PAGE_SIDE / longer)
            } else {
                LONG_SIDE / longer
            }
            val width = imageWidth * scale
            val height = imageHeight * scale
            return PagePlacement(width, height, 0f, 0f, width, height)
        }
        val isLandscape = imageWidth > imageHeight
        val pageWidth = if (isLandscape) size.height else size.width
        val pageHeight = if (isLandscape) size.width else size.height
        val scale = min(pageWidth / imageWidth, pageHeight / imageHeight)
        val width = imageWidth * scale
        val height = imageHeight * scale
        return PagePlacement(
            pageWidth, pageHeight, (pageWidth - width) / 2, (pageHeight - height) / 2, width, height
        )
    }

    /** The largest power of two that still leaves [maxSide] pixels; [maxSide] 0 is no limit. */
    fun sampleSize(width: Int, height: Int, maxSide: Int): Int {
        if (maxSide <= 0) {
            return 1
        }
        var sample = 1
        while (max(width, height) / (sample * 2) >= maxSide) {
            sample *= 2
        }
        return sample
    }

    /** As [sampleSize], and never more than [maxPixels] in memory. */
    fun boundedSampleSize(width: Int, height: Int, maxSide: Int, maxPixels: Long): Int {
        var sample = sampleSize(width, height, maxSide)
        while ((width / sample).toLong() * (height / sample) > maxPixels) {
            sample *= 2
        }
        return sample
    }

    /** Never larger than it is; [maxSide] 0 is no limit. */
    fun fit(width: Int, height: Int, maxSide: Int): Pair<Int, Int> {
        val longer = max(width, height)
        if (maxSide <= 0 || longer <= maxSide) {
            return width to height
        }
        val scale = maxSide / longer.toFloat()
        return (width * scale).roundToInt().coerceAtLeast(1) to
            (height * scale).roundToInt().coerceAtLeast(1)
    }
}

object ToolNames {
    /** [name] itself, then with a number before the extension. */
    fun candidates(name: String): Sequence<String> {
        val base = withoutExtension(name)
        val extension = name.substring(base.length)
        return sequenceOf(name) + generateSequence(1) { it + 1 }.map { "$base ($it)$extension" }
    }

    fun withExtension(name: String, extension: String): String {
        val trimmed = name.trim()
        return if (trimmed.endsWith(".$extension", true)) trimmed else "$trimmed.$extension"
    }

    fun withoutExtension(name: String): String {
        val dot = name.lastIndexOf('.')
        return if (dot > 0) name.substring(0, dot) else name
    }
}
