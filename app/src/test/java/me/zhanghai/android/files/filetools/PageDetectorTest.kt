/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filetools

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

class PageDetectorTest {
    private val width = 750
    private val height = 1000
    private val tilted = listOf(0.16f, 0.14f, 0.82f, 0.1f, 0.9f, 0.88f, 0.1f, 0.84f)

    private fun rgb(red: Float, green: Float, blue: Float): Int {
        fun part(value: Float) = value.toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (part(red) shl 16) or (part(green) shl 8) or part(blue)
    }

    private fun isInside(corners: List<Float>, x: Float, y: Float): Boolean =
        (0..3).all {
            val next = (it + 1) % 4
            val x1 = corners[2 * it] * width
            val y1 = corners[2 * it + 1] * height
            val x2 = corners[2 * next] * width
            val y2 = corners[2 * next + 1] * height
            (x2 - x1) * (y - y1) - (y2 - y1) * (x - x1) >= 0
        }

    /** [table] and [paper] give red, green and blue; [light] is how much falls on a point. */
    private fun photo(
        corners: List<Float>?,
        noise: Float = 3f,
        light: (Float, Float) -> Float = { _, _ -> 1f },
        paper: (Float, Float) -> FloatArray = { _, _ -> floatArrayOf(235f, 233f, 226f) },
        table: (Float, Float) -> FloatArray
    ): IntArray {
        val random = Random(7)
        return IntArray(width * height) {
            val x = (it % width).toFloat()
            val y = (it / width).toFloat()
            val isPaper = corners != null && isInside(corners, x, y)
            val color = if (isPaper) paper(x, y) else table(x, y)
            val factor = light(x, y)
            val grain = (random.nextFloat() - 0.5f) * 2 * noise
            rgb(color[0] * factor + grain, color[1] * factor + grain, color[2] * factor + grain)
        }
    }

    private fun printed(x: Float, y: Float): FloatArray {
        val isLine = y % 24 < 10 && x in 190f..590f && y in 200f..780f
        return if (isLine && (x * 0.7f + y).toInt() % 9 < 5) {
            floatArrayOf(40f, 40f, 45f)
        } else {
            floatArrayOf(235f, 233f, 226f)
        }
    }

    private fun assertFound(corners: List<Float>, pixels: IntArray, tolerance: Float = 0.012f) {
        val found = PageDetector.detect(pixels, width, height)
        assertNotNull(found)
        val error = (0..3).maxOf {
            hypot(
                (found!![2 * it] - corners[2 * it]) * width,
                (found[2 * it + 1] - corners[2 * it + 1]) * height
            )
        }
        assertTrue("$found is off by $error", error <= tolerance * height)
    }

    @Test
    fun paperOnADarkTable() {
        assertFound(tilted, photo(tilted, paper = ::printed) { _, _ -> floatArrayOf(70f, 55f, 45f) },
            0.005f)
    }

    @Test
    fun paperOnAnAlmostWhiteTable() {
        assertFound(tilted, photo(tilted, noise = 4f, paper = ::printed) { _, _ ->
            floatArrayOf(217f, 216f, 212f)
        })
    }

    @Test
    fun sameBrightnessButAnotherColor() {
        assertFound(tilted, photo(tilted) { _, _ -> floatArrayOf(255f, 226f, 190f) })
    }

    @Test
    fun aShadowAcrossThePage() {
        // The hand holding the phone: a soft edge through the page and the table.
        val shadow = { x: Float, y: Float ->
            val distance = x * 0.8f + y * 0.6f - 650f
            0.45f + 0.55f * ((distance + 25f) / 50f).coerceIn(0f, 1f)
        }
        assertFound(tilted, photo(tilted, light = shadow, paper = ::printed) { _, _ ->
            floatArrayOf(120f, 95f, 75f)
        })
    }

    @Test
    fun woodenBoardsThatRunOnUnderThePage() {
        assertFound(tilted, photo(tilted, noise = 6f, paper = ::printed) { x, y ->
            val board = (x / 95).toInt()
            val gap = if (x % 95 < 5) 0.35f else 1f
            val grain = 1 + 0.12f * sin(x * 0.45f + 3 * sin(y * 0.01f + board))
            val tone = (0.85f + 0.1f * (board * 7 % 4)) * gap * grain
            floatArrayOf(165f * tone, 120f * tone, 80f * tone)
        })
    }

    @Test
    fun aCheckeredTableclothWithThingsOnIt() {
        assertFound(tilted, photo(tilted, noise = 5f, paper = ::printed) { x, y ->
            val isDark = ((x / 28).toInt() + (y / 28).toInt()) % 2 == 0
            when {
                hypot(x - 690, y - 120) < 45 -> floatArrayOf(250f, 250f, 250f)
                isDark -> floatArrayOf(150f, 40f, 45f)
                else -> floatArrayOf(205f, 190f, 185f)
            }
        }, 0.015f)
    }

    @Test
    fun aTableInsideThePageIsNotThePage() {
        assertFound(tilted, photo(tilted, paper = { x, y ->
            val isFrame = x in 200f..560f && y in 260f..700f &&
                !(x in 206f..554f && y in 266f..694f)
            if (isFrame) floatArrayOf(20f, 20f, 20f) else floatArrayOf(235f, 233f, 226f)
        }) { _, _ -> floatArrayOf(110f, 100f, 95f) })
    }

    @Test
    fun aPageTurnedByTwentyDegrees() {
        val turned = listOf(0.36f, 0.1f, 0.9f, 0.247f, 0.64f, 0.85f, 0.1f, 0.703f)
        assertFound(turned, photo(turned) { _, _ -> floatArrayOf(80f, 90f, 100f) })
    }

    @Test
    fun aPageThatFillsThePhotoToOneSide() {
        val cut = listOf(0f, 0.1f, 0.85f, 0.08f, 0.88f, 0.9f, 0f, 0.92f)
        assertFound(cut, photo(cut) { _, _ -> floatArrayOf(70f, 60f, 50f) }, 0.02f)
    }

    @Test
    fun nothingToFind() {
        assertNull(PageDetector.detect(photo(null) { _, _ -> floatArrayOf(120f, 110f, 100f) },
            width, height))
        assertNull(PageDetector.detect(IntArray(100), 10, 10))
    }

    @Test
    fun theOrderIsClockwiseFromTheTopLeft() {
        val found = PageDetector.detect(
            photo(tilted) { _, _ -> floatArrayOf(60f, 60f, 60f) }, width, height
        )!!
        assertTrue(ScanMath.isValid(found))
        assertTrue(max(abs(found[0] - tilted[0]), abs(found[1] - tilted[1])) < 0.02f)
    }
}
