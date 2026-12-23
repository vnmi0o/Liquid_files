/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filetools

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanToneTest {
    private val width = 640
    private val height = 400

    private fun gray(value: Int): Int = (0xFF shl 24) or (value * 0x010101)

    /** Text on paper that gets darker to the right. */
    private fun page(x: Int, y: Int): Int {
        val paper = 230 - x * 120 / width
        return gray(if (isInk(x, y)) paper / 4 else paper)
    }

    private fun isInk(x: Int, y: Int): Boolean = y % 20 < 6 && x % 10 < 5

    private fun render(look: ScanLook): List<IntArray> {
        val shade = PaperShade.measure(width, height) { y, row ->
            for (x in row.indices) {
                row[x] = page(x, y)
            }
        }
        val paper = FloatArray(width)
        return (0 until height).map { y ->
            IntArray(width) { page(it, y) }.also {
                shade.readRow(y, paper)
                ScanTone.apply(look, it, paper)
            }
        }
    }

    @Test
    fun blackAndWhiteIgnoresTheShadow() {
        val rows = render(ScanLook.BLACK_AND_WHITE)
        for (y in rows.indices) {
            for (x in 0 until width) {
                assertEquals(if (isInk(x, y)) gray(0) else gray(255), rows[y][x])
            }
        }
    }

    @Test
    fun enhancedPaperIsWhiteEverywhere() {
        for (look in listOf(ScanLook.ENHANCED, ScanLook.GRAYSCALE)) {
            val rows = render(look)
            assertTrue((0 until width).all { rows[10][it] and 0xFF >= 245 })
            assertTrue((0 until width).filter { isInk(it, 0) }.all { rows[0][it] and 0xFF < 60 })
        }
    }

    @Test
    fun theOriginalStaysAsItIs() {
        assertArrayEquals(IntArray(width) { page(it, 3) }, render(ScanLook.ORIGINAL)[3])
    }

    @Test
    fun grayscaleHasNoColor() {
        val pixels = intArrayOf((0xFF shl 24) or 0xC03020)
        ScanTone.apply(ScanLook.GRAYSCALE, pixels, floatArrayOf(230f))
        val color = pixels.single()
        assertEquals(color and 0xFF, color shr 8 and 0xFF)
        assertEquals(color and 0xFF, color shr 16 and 0xFF)
    }

    @Test
    fun bitsStartAtTheHighEnd() {
        val pixels = IntArray(10) { gray(if (it == 0 || it == 9) 255 else 0) }
        val row = ByteArray(2) { -1 }
        ScanTone.packBits(pixels, row)
        assertArrayEquals(byteArrayOf(0x80.toByte(), 0x40), row)
    }
}
