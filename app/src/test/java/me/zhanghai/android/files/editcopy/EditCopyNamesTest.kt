/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.editcopy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditCopyNamesTest {
    @Test
    fun candidates_numberBeforeExtension() {
        assertEquals(
            listOf("a.b.jpg", "a.b (1).jpg", "a.b (2).jpg"),
            EditCopyNames.candidates("a.b.jpg").take(3).toList()
        )
    }

    @Test
    fun candidates_withoutExtension() {
        assertEquals(
            listOf(".hidden", ".hidden (1)"),
            EditCopyNames.candidates(".hidden").take(2).toList()
        )
    }

    @Test
    fun imageName_sameFormatKeepsName() {
        assertEquals("IMG.JPEG", ImageFormat.JPEG.fileName("IMG.JPEG", "image/jpeg"))
    }

    @Test
    fun imageName_otherFormatChangesExtension() {
        assertEquals("IMG.jpg", ImageFormat.JPEG.fileName("IMG.heic", "image/heic"))
        assertEquals("IMG.webp", ImageFormat.WEBP.fileName("IMG", "image/webp"))
    }

    @Test
    fun imageFormat_ofUnwritableType() {
        assertNull(ImageFormat.of("image/heic"))
    }

    @Test
    fun sampleSize_leavesAtLeastTheWantedSide() {
        assertEquals(1, ImageSizes.sampleSize(4000, 3000, 0))
        assertEquals(1, ImageSizes.sampleSize(4000, 3000, 2048))
        assertEquals(2, ImageSizes.sampleSize(4096, 3000, 2048))
        assertEquals(4, ImageSizes.sampleSize(3000, 8000, 2000))
    }

    @Test
    fun fit_scalesDownOnly() {
        assertEquals(2048 to 1536, ImageSizes.fit(4000, 3000, 2048))
        assertEquals(640 to 480, ImageSizes.fit(640, 480, 2048))
        assertEquals(4000 to 3000, ImageSizes.fit(4000, 3000, 0))
        assertEquals(1280 to 1, ImageSizes.fit(100000, 10, 1280))
    }

    @Test
    fun aPictureWithinTheSizeIsKept() {
        assertTrue(ImageSizes.isAlreadyWithin(1600, 1200, 2048))
        assertTrue(ImageSizes.isAlreadyWithin(1536, 2048, 2048))
        assertFalse(ImageSizes.isAlreadyWithin(1536, 2049, 2048))
        assertFalse(ImageSizes.isAlreadyWithin(1600, 1200, 0))
    }
}
