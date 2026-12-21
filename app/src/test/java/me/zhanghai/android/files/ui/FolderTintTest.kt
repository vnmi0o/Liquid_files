/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderTintTest {
    private fun red(c: Int) = c shr 16 and 0xFF
    private fun green(c: Int) = c shr 8 and 0xFF
    private fun blue(c: Int) = c and 0xFF

    @Test
    fun whiteAndBlackThemesGiveNeutralGrey() {
        for (colourless in listOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFF808080.toInt())) {
            val day = FolderTint.soften(colourless, night = false)
            val night = FolderTint.soften(colourless, night = true)
            assertEquals(red(day), green(day))
            assertEquals(green(day), blue(day))
            assertEquals(red(night), blue(night))
            assertNotEquals(day, night)
        }
    }

    @Test
    fun nightFoldersAreLighterThanDayFolders() {
        val pink = 0xFFE91E63.toInt()
        assertTrue(red(FolderTint.soften(pink, true)) > red(FolderTint.soften(pink, false)))
    }

    @Test
    fun colouredThemeKeepsItsHueButIsSofterThanTheThemeColour() {
        val pink = 0xFFE91E63.toInt()
        val soft = FolderTint.soften(pink, night = true)
        assertNotEquals(pink, soft)
        assertTrue("still pinkish", red(soft) > green(soft) && red(soft) > blue(soft) - 40)
        assertTrue("softer than the theme colour", green(soft) > green(pink))
    }

    private fun saturation(c: Int): Float {
        val r = red(c) / 255f
        val g = green(c) / 255f
        val b = blue(c) / 255f
        val high = maxOf(r, g, b)
        val low = minOf(r, g, b)
        val lightness = (high + low) / 2f
        return if (high == low) 0f else (high - low) / (1f - Math.abs(2f * lightness - 1f))
    }

    @Test
    fun saturationIsCappedSoFoldersNeverShoutLikeTheThemeColour() {
        for (theme in listOf(0xFFE91E63.toInt(), 0xFF2196F3.toInt(), 0xFFFF5722.toInt())) {
            assertTrue(saturation(theme) > 0.7f)
            assertTrue(saturation(FolderTint.soften(theme, true)) < 0.55f)
            assertTrue(saturation(FolderTint.soften(theme, false)) < 0.55f)
        }
    }

    @Test
    fun blueThemeStaysBlue() {
        val soft = FolderTint.soften(0xFF2196F3.toInt(), night = false)
        assertTrue(blue(soft) > red(soft))
    }
}
