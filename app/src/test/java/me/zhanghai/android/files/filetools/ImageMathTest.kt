/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filetools

import org.junit.Assert.assertEquals
import org.junit.Test

class ImageMathTest {
    @Test
    fun aFittedPageHasTheShapeOfThePicture() {
        val placement = ImageMath.place(3000, 4000, PageSize.FIT)
        assertEquals(841.89f, placement.pageHeight, 0.1f)
        assertEquals(631.4f, placement.pageWidth, 0.1f)
        assertEquals(placement.pageWidth, placement.width, 0f)
    }

    @Test
    fun aLongScreenshotStaysReadable() {
        val placement = ImageMath.place(1000, 10000, PageSize.FIT)
        assertEquals(595.28f, placement.pageWidth, 0.1f)
        assertEquals(14400f, ImageMath.place(100, 10000, PageSize.FIT).pageHeight, 0.1f)
    }

    @Test
    fun paperTurnsWithThePictureAndCentresIt() {
        val placement = ImageMath.place(4000, 1000, PageSize.A4)
        assertEquals(841.89f, placement.pageWidth, 0f)
        assertEquals(841.89f, placement.width, 0.1f)
        assertEquals(0f, placement.x, 0.1f)
        assertEquals((595.28f - placement.height) / 2, placement.y, 0.1f)
    }

    @Test
    fun picturesAreNeverEnlarged() {
        assertEquals(800 to 600, ImageMath.fit(800, 600, 1000))
        assertEquals(800 to 600, ImageMath.fit(800, 600, 0))
        assertEquals(1000 to 750, ImageMath.fit(4000, 3000, 1000))
        assertEquals(1 to 100, ImageMath.fit(10, 10000, 100))
    }

    @Test
    fun decodingLeavesEnoughPixels() {
        assertEquals(1, ImageMath.sampleSize(4000, 3000, 0))
        assertEquals(1, ImageMath.sampleSize(4000, 3000, 2001))
        assertEquals(2, ImageMath.sampleSize(4000, 3000, 2000))
        assertEquals(8, ImageMath.sampleSize(4000, 3000, 300))
    }

    @Test
    fun takenNamesGetANumberBeforeTheExtension() {
        assertEquals(
            listOf("a.b.pdf", "a.b (1).pdf", "a.b (2).pdf"),
            ToolNames.candidates("a.b.pdf").take(3).toList()
        )
        assertEquals(".pdf (1)", ToolNames.candidates(".pdf").elementAt(1))
        assertEquals("Scan.pdf", ToolNames.withExtension(" Scan ", "pdf"))
        assertEquals("Scan.PDF", ToolNames.withExtension("Scan.PDF", "pdf"))
    }

    @Test
    fun aHugePhotoIsNotDecodedInFull() {
        assertEquals(1, ImageMath.boundedSampleSize(4640, 3480, 0, 24_000_000))
        assertEquals(2, ImageMath.boundedSampleSize(8192, 6144, 0, 24_000_000))
        assertEquals(4, ImageMath.boundedSampleSize(16320, 12240, 0, 24_000_000))
        assertEquals(4, ImageMath.boundedSampleSize(8192, 6144, 2000, 24_000_000))
    }
}
