/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filetools

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The four corners of a page in a photo: x and y as fractions of the photo's size, clockwise,
 * starting with the corner that ends up at the top left. Turning the page starts elsewhere.
 */
object ScanMath {
    val WHOLE_PHOTO = listOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f)
    val DEFAULT_CORNERS = listOf(0.08f, 0.08f, 0.92f, 0.08f, 0.92f, 0.92f, 0.08f, 0.92f)

    private const val MIN_AREA = 0.01f
    private const val PAPER_TOLERANCE = 0.12f

    fun area(corners: FloatArray): Float {
        var sum = 0f
        for (index in 0..3) {
            val next = (index + 1) % 4
            sum += corners[2 * index] * corners[2 * next + 1] -
                corners[2 * next] * corners[2 * index + 1]
        }
        return sum / 2
    }

    /** Whether it bulges at every corner, in either direction of travel. */
    fun isConvex(corners: FloatArray): Boolean {
        var positive = 0
        for (index in 0..3) {
            val next = (index + 1) % 4
            val last = (index + 2) % 4
            val cross =
                (corners[2 * next] - corners[2 * index]) *
                    (corners[2 * last + 1] - corners[2 * next + 1]) -
                    (corners[2 * next + 1] - corners[2 * index + 1]) *
                    (corners[2 * last] - corners[2 * next])
            if (cross == 0f) {
                return false
            }
            if (cross > 0) {
                positive++
            }
        }
        return positive == 0 || positive == 4
    }

    /** Clockwise, convex and not tiny. */
    fun isValid(corners: List<Float>): Boolean {
        val array = corners.toFloatArray()
        return array.size == 8 && isConvex(array) && area(array) >= MIN_AREA
    }

    /** [corners] in any order round the page, as clockwise from the one nearest the top left. */
    fun fromTopLeft(corners: List<Float>): List<Float> {
        val points = corners.chunked(2)
        val clockwise = if (area(corners.toFloatArray()) < 0) points.asReversed() else points
        val first = clockwise.indices.minByOrNull { clockwise[it][0] + clockwise[it][1] }!!
        return List(4) { clockwise[(first + it) % 4] }.flatten()
    }

    fun isWholePhoto(corners: List<Float>): Boolean =
        corners.size == 8 && corners.all { it == 0f || it == 1f }

    fun turnRight(corners: List<Float>): List<Float> = corners.takeLast(2) + corners.dropLast(2)

    /**
     * The size of the straightened page, at the resolution it has in the photo.
     *
     * @param paperRatio longer side by shorter side of the paper it will be put on; a page that is
     * nearly that shape gets it exactly, so tilt does not leave margins.
     * @param maxSide 0 for no limit.
     */
    fun outputSize(
        corners: List<Float>,
        photoWidth: Int,
        photoHeight: Int,
        paperRatio: Float?,
        maxSide: Int
    ): Pair<Int, Int> {
        fun distance(from: Int, to: Int): Float = hypot(
            (corners[2 * to] - corners[2 * from]) * photoWidth,
            (corners[2 * to + 1] - corners[2 * from + 1]) * photoHeight
        )
        var width = max(distance(0, 1), distance(3, 2)).coerceAtLeast(1f)
        var height = max(distance(0, 3), distance(1, 2)).coerceAtLeast(1f)
        if (paperRatio != null) {
            val ratio = max(width, height) / min(width, height)
            if (ratio in paperRatio * (1 - PAPER_TOLERANCE)..paperRatio * (1 + PAPER_TOLERANCE)) {
                if (width > height) {
                    height = width / paperRatio
                } else {
                    width = height / paperRatio
                }
            }
        }
        val scale = if (maxSide > 0) min(1f, maxSide / max(width, height)) else 1f
        return (width * scale).roundToInt().coerceAtLeast(1) to
            (height * scale).roundToInt().coerceAtLeast(1)
    }
}
