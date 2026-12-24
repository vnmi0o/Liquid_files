/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.editcopy

import kotlin.math.max
import kotlin.math.roundToInt

object EditCopyNames {
    fun withoutExtension(name: String): String {
        val dot = name.lastIndexOf('.')
        return if (dot > 0) name.substring(0, dot) else name
    }

    /** [name] itself, then with a number before the extension. */
    fun candidates(name: String): Sequence<String> {
        val base = withoutExtension(name)
        val extension = name.substring(base.length)
        return sequenceOf(name) + generateSequence(1) { it + 1 }.map { "$base ($it)$extension" }
    }
}

enum class ImageFormat(val extension: String, private val mimeType: String) {
    JPEG("jpg", "image/jpeg"),
    PNG("png", "image/png"),
    WEBP("webp", "image/webp");

    /** What [name], a picture of [sourceMimeType], is called once saved in this format. */
    fun fileName(name: String, sourceMimeType: String): String =
        if (sourceMimeType == mimeType && name.lastIndexOf('.') > 0) {
            name
        } else {
            "${EditCopyNames.withoutExtension(name)}.$extension"
        }

    companion object {
        fun of(mimeType: String): ImageFormat? = values().find { it.mimeType == mimeType }
    }
}

object ImageSizes {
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

    /** Whether [maxSide] changes nothing, as pictures are never enlarged. */
    fun isAlreadyWithin(width: Int, height: Int, maxSide: Int): Boolean =
        maxSide > 0 && max(width, height) <= maxSide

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
