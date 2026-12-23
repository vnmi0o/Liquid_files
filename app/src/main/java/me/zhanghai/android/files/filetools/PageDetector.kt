/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filetools

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Finds the sheet of paper in a photo, without any library.
 *
 * Print is closed away on a small copy, straight edges are collected with a Hough transform over
 * all colour channels, and every plausible four-sided shape made of them is scored by how much of
 * its outline is really there, whether its edges stop at the corners (table boards run on), whether
 * the inside is the lighter side and how large it is. The winner is then refined on the photo given.
 */
object PageDetector {
    private const val WORK_SIDE = 320
    private const val ANGLES = 180
    private const val MAX_LINES = 18
    private const val MIN_AREA = 0.1f
    private const val MIN_SCORE = 0.42f
    private const val FRAME_SUPPORT = 0.35f
    private const val UNREST_PENALTY = 0.6f
    private const val GRID = 16
    private const val REFINE_SAMPLES = 60

    /** Distance [rho] along the normal at [angle], in radians. */
    private class Line(val angle: Float, val rho: Float, val isFrame: Boolean = false) {
        val nx = cos(angle)
        val ny = sin(angle)
    }

    private class Gradient(val width: Int, val height: Int) {
        val strength = FloatArray(width * height)
        val dx = FloatArray(width * height)
        val dy = FloatArray(width * height)
    }

    private class Side(val support: Float, val brightInside: Float)

    /**
     * @param pixels colours in rows; around 1000 pixels on the longer side is plenty.
     * @return x and y as fractions of the size, clockwise from the top left, or null when nothing
     * looks enough like a page.
     */
    fun detect(pixels: IntArray, width: Int, height: Int): List<Float>? {
        if (width < 32 || height < 32 || pixels.size < width * height) {
            return null
        }
        val factor = ceil(max(width, height) / WORK_SIDE.toFloat()).toInt().coerceAtLeast(1)
        val smallWidth = width / factor
        val smallHeight = height / factor
        if (smallWidth < 24 || smallHeight < 24) {
            return null
        }
        val channels = shrink(pixels, width, factor, smallWidth, smallHeight)
        val radius = max(2, max(smallWidth, smallHeight) / 80)
        for (index in channels.indices) {
            channels[index] = blur(
                close(channels[index], smallWidth, smallHeight, radius), smallWidth, smallHeight
            )
        }
        val gradient = gradient(channels, smallWidth, smallHeight)
        val threshold = edgeThreshold(gradient)
        val lines = findLines(gradient, threshold) + frameLines(smallWidth, smallHeight)
        val quad = bestQuad(lines, gradient, threshold) ?: return null
        // First without the print, which may be a stronger edge than the border next to it.
        val closed = refine(pack(channels), smallWidth, smallHeight, quad, 5)
        val scaled = FloatArray(8) { (closed[it] + 0.5f) * factor - 0.5f }
        val refined = refine(pixels, width, height, scaled, factor + 2)
        val normalized = List(8) {
            ((refined[it] + 0.5f) / if (it % 2 == 0) width else height).coerceIn(0f, 1f)
        }
        val ordered = ScanMath.fromTopLeft(normalized)
        return ordered.takeIf { ScanMath.isValid(it) }
    }

    private fun shrink(
        pixels: IntArray,
        width: Int,
        factor: Int,
        smallWidth: Int,
        smallHeight: Int
    ): Array<FloatArray> {
        val channels = Array(3) { FloatArray(smallWidth * smallHeight) }
        val area = (factor * factor).toFloat()
        for (y in 0 until smallHeight) {
            for (x in 0 until smallWidth) {
                var red = 0
                var green = 0
                var blue = 0
                for (sourceY in y * factor until (y + 1) * factor) {
                    val row = sourceY * width
                    for (sourceX in x * factor until (x + 1) * factor) {
                        val color = pixels[row + sourceX]
                        red += color shr 16 and 0xFF
                        green += color shr 8 and 0xFF
                        blue += color and 0xFF
                    }
                }
                val index = y * smallWidth + x
                channels[0][index] = red / area
                channels[1][index] = green / area
                channels[2][index] = blue / area
            }
        }
        return channels
    }

    private fun pack(channels: Array<FloatArray>): IntArray =
        IntArray(channels[0].size) { index ->
            channels.fold(0) { color, channel ->
                (color shl 8) or channel[index].roundToInt().coerceIn(0, 0xFF)
            }
        }

    /** Spreads light over print and thin dark lines, then takes it back at real borders. */
    private fun close(source: FloatArray, width: Int, height: Int, radius: Int): FloatArray =
        extreme(extreme(source, width, height, radius, true), width, height, radius, false)

    private fun extreme(
        source: FloatArray,
        width: Int,
        height: Int,
        radius: Int,
        isMax: Boolean
    ): FloatArray {
        fun pass(input: FloatArray, isRow: Boolean): FloatArray {
            val output = FloatArray(input.size)
            for (y in 0 until height) {
                for (x in 0 until width) {
                    val position = if (isRow) x else y
                    val last = (if (isRow) width else height) - 1
                    var value = input[y * width + x]
                    for (other in max(0, position - radius)..min(last, position + radius)) {
                        val candidate =
                            if (isRow) input[y * width + other] else input[other * width + x]
                        if (if (isMax) candidate > value else candidate < value) {
                            value = candidate
                        }
                    }
                    output[y * width + x] = value
                }
            }
            return output
        }
        return pass(pass(source, true), false)
    }

    private fun blur(source: FloatArray, width: Int, height: Int): FloatArray {
        val weights = floatArrayOf(1f, 4f, 6f, 4f, 1f)
        fun pass(input: FloatArray, stepX: Int, stepY: Int): FloatArray {
            val output = FloatArray(input.size)
            for (y in 0 until height) {
                for (x in 0 until width) {
                    var sum = 0f
                    for (offset in -2..2) {
                        val otherX = (x + offset * stepX).coerceIn(0, width - 1)
                        val otherY = (y + offset * stepY).coerceIn(0, height - 1)
                        sum += weights[offset + 2] * input[otherY * width + otherX]
                    }
                    output[y * width + x] = sum / 16f
                }
            }
            return output
        }
        return pass(pass(source, 1, 0), 0, 1)
    }

    /** At each point, that of the channel that changes most; it points to the lighter side. */
    private fun gradient(channels: Array<FloatArray>, width: Int, height: Int): Gradient {
        val gradient = Gradient(width, height)
        for (y in 1 until height - 1) {
            for (x in 1 until width - 1) {
                val index = y * width + x
                for (channel in channels) {
                    val dx = channel[index + 1 - width] + 2 * channel[index + 1] +
                        channel[index + 1 + width] - channel[index - 1 - width] -
                        2 * channel[index - 1] - channel[index - 1 + width]
                    val dy = channel[index + width - 1] + 2 * channel[index + width] +
                        channel[index + width + 1] - channel[index - width - 1] -
                        2 * channel[index - width] - channel[index - width + 1]
                    val strength = hypot(dx, dy) / 8
                    if (strength > gradient.strength[index]) {
                        gradient.strength[index] = strength
                        gradient.dx[index] = dx
                        gradient.dy[index] = dy
                    }
                }
            }
        }
        return gradient
    }

    private fun edgeThreshold(gradient: Gradient): Float {
        val histogram = IntArray(256)
        for (strength in gradient.strength) {
            histogram[(strength * 4).toInt().coerceAtMost(255)]++
        }
        var remaining = (gradient.strength.size * 0.12f).toInt()
        var level = 255
        while (level > 0 && remaining > 0) {
            remaining -= histogram[level--]
        }
        return (level / 4f).coerceIn(0.9f, 5f)
    }

    private fun findLines(gradient: Gradient, threshold: Float): List<Line> {
        val width = gradient.width
        val height = gradient.height
        val reach = ceil(hypot(width.toFloat(), height.toFloat())).toInt() + 1
        val stride = 2 * reach + 1
        val votes = FloatArray(ANGLES * stride)
        val cosines = FloatArray(ANGLES) { cos(Math.PI * it / ANGLES).toFloat() }
        val sines = FloatArray(ANGLES) { sin(Math.PI * it / ANGLES).toFloat() }
        for (y in 1 until height - 1) {
            for (x in 1 until width - 1) {
                val index = y * width + x
                val strength = gradient.strength[index]
                if (strength < threshold) {
                    continue
                }
                // Only the ridge of an edge votes.
                val stepX = (gradient.dx[index] / (8 * strength)).roundToInt()
                val stepY = (gradient.dy[index] / (8 * strength)).roundToInt()
                val step = stepY * width + stepX
                if (strength < gradient.strength[index + step] ||
                    strength < gradient.strength[index - step]) {
                    continue
                }
                val angle =
                    Math.toDegrees(atan2(gradient.dy[index], gradient.dx[index]).toDouble())
                        .roundToInt()
                // A faint edge counts nearly as much as a strong one.
                val weight = sqrt(min(strength / threshold, 4f))
                for (offset in -4..4) {
                    val bin = Math.floorMod(angle + offset, ANGLES)
                    val rho = (x * cosines[bin] + y * sines[bin]).roundToInt() + reach
                    votes[bin * stride + rho] += weight
                }
            }
        }
        val lines = mutableListOf<Line>()
        val minVotes = min(width, height) * 0.12f
        while (lines.size < MAX_LINES) {
            var best = -1
            var bestVotes = minVotes
            for (index in votes.indices) {
                if (votes[index] > bestVotes) {
                    bestVotes = votes[index]
                    best = index
                }
            }
            if (best < 0) {
                break
            }
            val bin = best / stride
            val rho = best % stride - reach
            lines += Line((Math.PI * bin / ANGLES).toFloat(), rho.toFloat())
            for (offset in -5..5) {
                val other = bin + offset
                val wrapped = Math.floorMod(other, ANGLES)
                val center = (if (other == wrapped) rho else -rho) + reach
                for (near in max(0, center - 5)..min(stride - 1, center + 5)) {
                    votes[wrapped * stride + near] = 0f
                }
            }
        }
        return lines
    }

    /** The edges of the photo stand in for a side that did not fit into it. */
    private fun frameLines(width: Int, height: Int): List<Line> {
        val right = (Math.PI / 2).toFloat()
        return listOf(
            Line(0f, 1f, true), Line(0f, width - 2f, true),
            Line(right, 1f, true), Line(right, height - 2f, true)
        )
    }

    private fun bestQuad(lines: List<Line>, gradient: Gradient, threshold: Float): FloatArray? {
        val pairs = mutableListOf<Pair<Line, Line>>()
        for (first in lines.indices) {
            for (second in first + 1 until lines.size) {
                if (angleBetween(lines[first], lines[second]) < 0.6f) {
                    pairs += lines[first] to lines[second]
                }
            }
        }
        val cache = HashMap<Long, Side>()
        var best: FloatArray? = null
        var bestScore = MIN_SCORE
        for (first in pairs.indices) {
            for (second in first + 1 until pairs.size) {
                val (a, b) = pairs[first]
                val (c, d) = pairs[second]
                val sides = arrayOf(a, c, b, d)
                if (sides.count { it.isFrame } > 2 ||
                    angleBetween(a, c) < 0.8f || angleBetween(b, d) < 0.8f) {
                    continue
                }
                val quad = corners(sides, gradient.width, gradient.height) ?: continue
                val area = abs(ScanMath.area(quad)) / (gradient.width * gradient.height)
                if (area < MIN_AREA) {
                    continue
                }
                // The best this one could still reach.
                val sizeFactor = area.pow(0.3f)
                if (sizeFactor * 1.1f <= bestScore) {
                    continue
                }
                var score = score(quad, sides, gradient, threshold, cache) * sizeFactor
                if (score > bestScore) {
                    score *= 1 - UNREST_PENALTY * unrest(quad, gradient, threshold)
                }
                if (score > bestScore) {
                    bestScore = score
                    best = quad
                }
            }
        }
        return best
    }

    /** How much of the inside is edges; once its print is closed, a page is quiet. */
    private fun unrest(quad: FloatArray, gradient: Gradient, threshold: Float): Float {
        var count = 0
        for (row in 1..GRID) {
            val down = 0.05f + 0.9f * row / (GRID + 1)
            for (column in 1..GRID) {
                val right = 0.05f + 0.9f * column / (GRID + 1)
                val x = (quad[0] * (1 - right) + quad[2] * right) * (1 - down) +
                    (quad[6] * (1 - right) + quad[4] * right) * down
                val y = (quad[1] * (1 - right) + quad[3] * right) * (1 - down) +
                    (quad[7] * (1 - right) + quad[5] * right) * down
                val sampleX = x.roundToInt().coerceIn(0, gradient.width - 1)
                val sampleY = y.roundToInt().coerceIn(0, gradient.height - 1)
                if (gradient.strength[sampleY * gradient.width + sampleX] > threshold) {
                    count++
                }
            }
        }
        return count / (GRID * GRID).toFloat()
    }

    private fun angleBetween(first: Line, second: Line): Float {
        val difference = abs(first.angle - second.angle)
        return min(difference, Math.PI.toFloat() - difference)
    }

    /** Where [sides] meet, going round clockwise; null when that is not a usable shape. */
    private fun corners(sides: Array<Line>, width: Int, height: Int): FloatArray? {
        val quad = FloatArray(8)
        for (corner in 0..3) {
            val first = sides[(corner + 3) % 4]
            val second = sides[corner]
            val determinant = first.nx * second.ny - first.ny * second.nx
            if (abs(determinant) < 1e-3f) {
                return null
            }
            val x = (first.rho * second.ny - second.rho * first.ny) / determinant
            val y = (first.nx * second.rho - second.nx * first.rho) / determinant
            if (x < -0.04f * width || x > 1.04f * width ||
                y < -0.04f * height || y > 1.04f * height) {
                return null
            }
            quad[2 * corner] = x
            quad[2 * corner + 1] = y
        }
        if (!ScanMath.isConvex(quad)) {
            return null
        }
        for (corner in 0..3) {
            val next = (corner + 1) % 4
            val previous = (corner + 3) % 4
            val ax = quad[2 * next] - quad[2 * corner]
            val ay = quad[2 * next + 1] - quad[2 * corner + 1]
            val bx = quad[2 * previous] - quad[2 * corner]
            val by = quad[2 * previous + 1] - quad[2 * corner + 1]
            val lengths = hypot(ax, ay) * hypot(bx, by)
            if (lengths < 100f || abs(ax * bx + ay * by) / lengths > 0.7f) {
                return null
            }
        }
        return quad
    }

    private fun score(
        quad: FloatArray,
        sides: Array<Line>,
        gradient: Gradient,
        threshold: Float,
        cache: MutableMap<Long, Side>
    ): Float {
        var sum = 0f
        var weakest = 1f
        var bright = 0f
        var overrun = 0f
        val centerX = (quad[0] + quad[2] + quad[4] + quad[6]) / 4
        val centerY = (quad[1] + quad[3] + quad[5] + quad[7]) / 4
        for (side in 0..3) {
            val x1 = quad[2 * side]
            val y1 = quad[2 * side + 1]
            val x2 = quad[(2 * side + 2) % 8]
            val y2 = quad[(2 * side + 3) % 8]
            if (sides[side].isFrame) {
                sum += FRAME_SUPPORT
                weakest = min(weakest, FRAME_SUPPORT)
                continue
            }
            val measured = measureCached(cache, gradient, threshold, x1, y1, x2, y2)
            sum += measured.support
            weakest = min(weakest, measured.support)
            // The normal on the right of the direction of travel, turned towards the centre.
            val inward =
                (centerX - x1) * -(y2 - y1) + (centerY - y1) * (x2 - x1)
            bright += if (inward >= 0) measured.brightInside else -measured.brightInside
            val stepX = (x2 - x1) * 0.15f
            val stepY = (y2 - y1) * 0.15f
            overrun += measure(gradient, threshold, x2 + stepX * 0.2f, y2 + stepY * 0.2f,
                x2 + stepX, y2 + stepY).support
            overrun += measure(gradient, threshold, x1 - stepX * 0.2f, y1 - stepY * 0.2f,
                x1 - stepX, y1 - stepY).support
        }
        val base = 0.6f * sum / 4 + 0.4f * weakest
        return base * (1 + 0.1f * bright / 4) * (1 - 0.25f * overrun / 8)
    }

    private fun measureCached(
        cache: MutableMap<Long, Side>,
        gradient: Gradient,
        threshold: Float,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float
    ): Side {
        fun part(value: Float): Long = (value.roundToInt() + 1024).toLong()
        val key = part(x1) or (part(y1) shl 12) or (part(x2) shl 24) or (part(y2) shl 36)
        return cache.getOrPut(key) { measure(gradient, threshold, x1, y1, x2, y2) }
    }

    /** How much of the segment lies on an edge that runs along it, and which side is lighter. */
    private fun measure(
        gradient: Gradient,
        threshold: Float,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float
    ): Side {
        val length = hypot(x2 - x1, y2 - y1)
        if (length < 1f) {
            return Side(0f, 0f)
        }
        val nx = -(y2 - y1) / length
        val ny = (x2 - x1) / length
        val count = (length / 3).toInt().coerceIn(4, 80)
        val weak = threshold * 0.6f
        var hits = 0
        var signs = 0
        var inside = 0
        for (index in 0..count) {
            val x = x1 + (x2 - x1) * index / count
            val y = y1 + (y2 - y1) * index / count
            var bestStrength = 0f
            var bestSign = 0
            for (offset in -2..2) {
                val sampleX = (x + nx * offset).roundToInt()
                val sampleY = (y + ny * offset).roundToInt()
                if (sampleX !in 1 until gradient.width - 1 ||
                    sampleY !in 1 until gradient.height - 1) {
                    continue
                }
                if (offset == 0) {
                    inside++
                }
                val position = sampleY * gradient.width + sampleX
                val strength = gradient.strength[position]
                if (strength < weak || strength <= bestStrength) {
                    continue
                }
                val along = (gradient.dx[position] * nx + gradient.dy[position] * ny) /
                    (8 * strength)
                if (abs(along) > 0.9f) {
                    bestStrength = strength
                    bestSign = if (along > 0) 1 else -1
                }
            }
            if (bestSign != 0) {
                hits++
                signs += bestSign
            }
        }
        if (inside < 2) {
            return Side(0f, 0f)
        }
        val consistency = if (hits == 0) 0f else abs(signs) / hits.toFloat()
        val support = hits / (count + 1f) * (0.6f + 0.4f * consistency)
        return Side(support, if (hits == 0) 0f else signs / (count + 1f))
    }

    /** Fits each side again to the border in [pixels], at most [range] away, and intersects the new sides. */
    private fun refine(
        pixels: IntArray,
        width: Int,
        height: Int,
        quad: FloatArray,
        range: Int
    ): FloatArray {
        val lines = Array(4) { side ->
            val x1 = quad[2 * side]
            val y1 = quad[2 * side + 1]
            val x2 = quad[(2 * side + 2) % 8]
            val y2 = quad[(2 * side + 3) % 8]
            fitSide(pixels, width, height, x1, y1, x2, y2, range)
        }
        val result = FloatArray(8)
        for (corner in 0..3) {
            val first = lines[(corner + 3) % 4]
            val second = lines[corner]
            val determinant = first[0] * second[1] - first[1] * second[0]
            var x = quad[2 * corner]
            var y = quad[2 * corner + 1]
            if (abs(determinant) > 1e-3f) {
                val newX = (first[2] * second[1] - second[2] * first[1]) / determinant
                val newY = (first[0] * second[2] - second[0] * first[2]) / determinant
                if (hypot(newX - x, newY - y) <= range * 2f) {
                    x = newX
                    y = newY
                }
            }
            result[2 * corner] = x
            result[2 * corner + 1] = y
        }
        return result
    }

    /** The line as its normal and distance, moved to the strongest step across it. */
    private fun fitSide(
        pixels: IntArray,
        width: Int,
        height: Int,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        range: Int
    ): FloatArray {
        val length = hypot(x2 - x1, y2 - y1).coerceAtLeast(1f)
        val tx = (x2 - x1) / length
        val ty = (y2 - y1) / length
        val nx = -ty
        val ny = tx
        val positions = mutableListOf<Float>()
        val offsets = mutableListOf<Float>()
        val profile = Array(3) { FloatArray(2 * range + 7) }
        val steps = FloatArray(2 * range + 1)
        for (index in 1 until REFINE_SAMPLES) {
            val along = length * index / REFINE_SAMPLES
            if (!readProfile(pixels, width, height, x1 + tx * along, y1 + ty * along, tx, ty,
                    profile)) {
                continue
            }
            var best = 0
            for (offset in steps.indices) {
                var step = 0f
                for (channel in profile) {
                    val after = channel[offset + 4] + channel[offset + 5] + channel[offset + 6]
                    val before = channel[offset] + channel[offset + 1] + channel[offset + 2]
                    step = max(step, abs(after - before) / 3)
                }
                // Prefers the border nearest to the one that was found.
                steps[offset] = step * (1 - 0.35f * abs(offset - range) / range)
                if (steps[offset] > steps[best]) {
                    best = offset
                }
            }
            if (steps[best] < 4f) {
                continue
            }
            var peak = best.toFloat()
            if (best in 1 until steps.size - 1) {
                val before = steps[best - 1]
                val after = steps[best + 1]
                val bend = before - 2 * steps[best] + after
                if (bend < -1e-3f) {
                    peak += (0.5f * (before - after) / bend).coerceIn(-0.5f, 0.5f)
                }
            }
            positions += along
            offsets += peak - range
        }
        if (positions.size < REFINE_SAMPLES / 5) {
            return floatArrayOf(nx, ny, nx * x1 + ny * y1)
        }
        // The median slope first, which print or a fold beside the border cannot pull away.
        val slopes = mutableListOf<Float>()
        for (first in positions.indices) {
            for (second in first + 1 until positions.size) {
                if (positions[second] - positions[first] > length / 8) {
                    slopes += (offsets[second] - offsets[first]) /
                        (positions[second] - positions[first])
                }
            }
        }
        var slope = if (slopes.isEmpty()) 0f else median(slopes)
        var shift = median(positions.indices.map { offsets[it] - slope * positions[it] })
        val errors = positions.indices.map { abs(offsets[it] - shift - slope * positions[it]) }
        val limit = max(1.5f, 1.5f * median(errors))
        val kept = positions.indices.filter { errors[it] <= limit }
        val meanPosition = kept.map { positions[it] }.average().toFloat()
        val meanOffset = kept.map { offsets[it] }.average().toFloat()
        var numerator = 0f
        var denominator = 0f
        for (index in kept) {
            val position = positions[index] - meanPosition
            numerator += position * (offsets[index] - meanOffset)
            denominator += position * position
        }
        if (denominator > 0) {
            slope = numerator / denominator
            shift = meanOffset - slope * meanPosition
        }
        val startX = x1 + nx * shift
        val startY = y1 + ny * shift
        val endX = x2 + nx * (shift + slope * length)
        val endY = y2 + ny * (shift + slope * length)
        val newLength = hypot(endX - startX, endY - startY).coerceAtLeast(1f)
        val newNx = -(endY - startY) / newLength
        val newNy = (endX - startX) / newLength
        return floatArrayOf(newNx, newNy, newNx * startX + newNy * startY)
    }

    private fun median(values: List<Float>): Float = values.sorted()[values.size / 2]

    /** Colours across the line through the point, averaged a little along it. */
    private fun readProfile(
        pixels: IntArray,
        width: Int,
        height: Int,
        x: Float,
        y: Float,
        tx: Float,
        ty: Float,
        profile: Array<FloatArray>
    ): Boolean {
        val count = profile[0].size
        for (index in 0 until count) {
            val offset = index - count / 2
            var red = 0
            var green = 0
            var blue = 0
            for (along in -2..2) {
                val sampleX = (x - ty * offset + tx * along * 2).roundToInt()
                val sampleY = (y + tx * offset + ty * along * 2).roundToInt()
                if (sampleX !in 0 until width || sampleY !in 0 until height) {
                    return false
                }
                val color = pixels[sampleY * width + sampleX]
                red += color shr 16 and 0xFF
                green += color shr 8 and 0xFF
                blue += color and 0xFF
            }
            profile[0][index] = red / 5f
            profile[1][index] = green / 5f
            profile[2][index] = blue / 5f
        }
        return true
    }
}
