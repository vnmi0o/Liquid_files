/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filetools

import kotlin.math.max
import kotlin.math.min

/** How a scanned page is cleaned up. */
enum class ScanLook { ORIGINAL, ENHANCED, GRAYSCALE, BLACK_AND_WHITE }

/** How bright the bare paper is in each part of a page, so that shadows can be divided away. */
class PaperShade private constructor(
    private val cell: Int,
    private val columns: Int,
    private val rows: Int,
    private val levels: FloatArray
) {
    /** The paper's brightness along row [y]. */
    fun readRow(y: Int, output: FloatArray) {
        val gridY = ((y + 0.5f) / cell - 0.5f).coerceIn(0f, rows - 1f)
        val top = gridY.toInt()
        val bottom = min(top + 1, rows - 1)
        val partY = gridY - top
        for (x in output.indices) {
            val gridX = ((x + 0.5f) / cell - 0.5f).coerceIn(0f, columns - 1f)
            val left = gridX.toInt()
            val right = min(left + 1, columns - 1)
            val partX = gridX - left
            val upper = levels[top * columns + left] * (1 - partX) +
                levels[top * columns + right] * partX
            val lower = levels[bottom * columns + left] * (1 - partX) +
                levels[bottom * columns + right] * partX
            output[x] = upper * (1 - partY) + lower * partY
        }
    }

    companion object {
        private const val CELLS = 32

        // A dark picture on the page is not a shadow.
        private const val DARKEST = 0.45f

        fun measure(width: Int, height: Int, readRow: (Int, IntArray) -> Unit): PaperShade {
            val cell = (max(width, height) / CELLS).coerceAtLeast(8)
            val columns = (width + cell - 1) / cell
            val rows = (height + cell - 1) / cell
            val levels = FloatArray(columns * rows)
            val pixels = IntArray(width)
            val histograms = Array(columns) { IntArray(256) }
            for (row in 0 until rows) {
                histograms.forEach { it.fill(0) }
                for (y in row * cell until min(height, (row + 1) * cell) step 2) {
                    readRow(y, pixels)
                    for (x in 0 until width step 2) {
                        histograms[x / cell][luminance(pixels[x])]++
                    }
                }
                for (column in 0 until columns) {
                    levels[row * columns + column] = percentile(histograms[column], 0.85f)
                }
            }
            val darkest = (levels.maxOrNull()!! * DARKEST).coerceAtLeast(1f)
            for (index in levels.indices) {
                levels[index] = max(levels[index], darkest)
            }
            return PaperShade(cell, columns, rows, smooth(levels, columns, rows))
        }

        private fun percentile(histogram: IntArray, fraction: Float): Float {
            var remaining = (histogram.sum() * (1 - fraction)).toInt()
            for (level in 255 downTo 0) {
                remaining -= histogram[level]
                if (remaining < 0) {
                    return level.toFloat()
                }
            }
            return 0f
        }

        private fun smooth(levels: FloatArray, columns: Int, rows: Int): FloatArray =
            FloatArray(levels.size) { index ->
                val column = index % columns
                val row = index / columns
                var sum = 0f
                var count = 0
                for (y in max(0, row - 1)..min(rows - 1, row + 1)) {
                    for (x in max(0, column - 1)..min(columns - 1, column + 1)) {
                        sum += levels[y * columns + x]
                        count++
                    }
                }
                sum / count
            }
    }
}

object ScanTone {
    private const val BLACK_POINT = 0.18f
    private const val WHITE_POINT = 0.9f
    private const val INK = 0.72f

    /** Changes one row of [pixels] in place; [paper] is the paper's brightness along it. */
    fun apply(look: ScanLook, pixels: IntArray, paper: FloatArray) {
        for (x in pixels.indices) {
            val color = pixels[x]
            pixels[x] = when (look) {
                ScanLook.ORIGINAL -> color
                ScanLook.ENHANCED -> OPAQUE or
                    (stretch(color shr 16 and 0xFF, paper[x]) shl 16) or
                    (stretch(color shr 8 and 0xFF, paper[x]) shl 8) or
                    stretch(color and 0xFF, paper[x])
                ScanLook.GRAYSCALE -> gray(stretch(luminance(color), paper[x]))
                ScanLook.BLACK_AND_WHITE ->
                    if (luminance(color) < paper[x] * INK) OPAQUE else gray(0xFF)
            }
        }
    }

    private fun stretch(value: Int, paper: Float): Int =
        ((value / paper - BLACK_POINT) / (WHITE_POINT - BLACK_POINT) * 255).toInt()
            .coerceIn(0, 0xFF)

    private fun gray(value: Int): Int = OPAQUE or (value shl 16) or (value shl 8) or value

    /**
     * One bit for each pixel, the first in the highest bit of a byte, 1 for white, as PDF wants
     * its rows.
     */
    fun packBits(pixels: IntArray, output: ByteArray) {
        output.fill(0)
        for (x in pixels.indices) {
            if (pixels[x] shr 8 and 0xFF >= 0x80) {
                output[x shr 3] = (output[x shr 3].toInt() or (0x80 shr (x and 7))).toByte()
            }
        }
    }

    private const val OPAQUE = 0xFF shl 24
}

private fun luminance(color: Int): Int =
    ((color shr 16 and 0xFF) * 77 + (color shr 8 and 0xFF) * 150 + (color and 0xFF) * 29) shr 8
