/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import me.zhanghai.android.files.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CategoryColorsTest {
    @Test
    fun filesGetTheirCategoryColour() {
        assertEquals(R.color.ios_accent_orange, CategoryColors.colorResForMime("image/png"))
        assertEquals(R.color.ios_accent_purple, CategoryColors.colorResForMime("video/mp4"))
        assertEquals(R.color.ios_accent_pink, CategoryColors.colorResForMime("audio/mpeg"))
        assertEquals(R.color.ios_accent_green, CategoryColors.colorResForMime("application/pdf"))
        assertEquals(R.color.ios_accent_teal, CategoryColors.colorResForMime("application/zip"))
    }

    @Test
    fun filesWithoutACategoryKeepTheirNormalIcon() {
        assertNull(CategoryColors.colorResForMime("application/octet-stream"))
        assertNull(CategoryColors.colorResForMime(null))
    }

    @Test
    fun everyCategoryHasItsOwnColour() {
        val colours = StorageCategory.values().map { CategoryColors.colorRes(it) }
        assertEquals(colours.size, colours.toSet().size)
        assertNotEquals(
            CategoryColors.colorRes(StorageCategory.IMAGES),
            CategoryColors.colorRes(StorageCategory.VIDEOS)
        )
    }
}
