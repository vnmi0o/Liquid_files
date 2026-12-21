/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class ScreenshotsDirectoryTest {
    private val root = "/storage/emulated/0"

    private fun existing(vararg dirs: String): (String) -> Boolean = { it in dirs.toSet() }

    @Test
    fun samsungLayout_picksDcimScreenshots() {
        // On a real tablet: only DCIM/Screenshots exists.
        val result = ScreenshotsDirectory.resolve(root, existing("$root/DCIM/Screenshots"))
        assertEquals("$root/DCIM/Screenshots", result)
    }

    @Test
    fun stockAndroidLayout_picksPicturesScreenshots() {
        val result = ScreenshotsDirectory.resolve(root, existing("$root/Pictures/Screenshots"))
        assertEquals("$root/Pictures/Screenshots", result)
    }

    @Test
    fun bothExist_prefersPicturesScreenshots() {
        val result = ScreenshotsDirectory.resolve(
            root, existing("$root/DCIM/Screenshots", "$root/Pictures/Screenshots")
        )
        assertEquals("$root/Pictures/Screenshots", result)
    }

    @Test
    fun noneExist_fallsBackToStockLocation() {
        val result = ScreenshotsDirectory.resolve(root, existing())
        assertEquals("$root/Pictures/Screenshots", result)
    }

    @Test
    fun trailingSlashInRoot_isIgnored() {
        val result = ScreenshotsDirectory.resolve("$root/", existing("$root/DCIM/Screenshots"))
        assertEquals("$root/DCIM/Screenshots", result)
    }

    @Test
    fun singularFolderNamesAreAlsoRecognised() {
        val result = ScreenshotsDirectory.resolve(root, existing("$root/DCIM/Screenshot"))
        assertEquals("$root/DCIM/Screenshot", result)
    }
}
