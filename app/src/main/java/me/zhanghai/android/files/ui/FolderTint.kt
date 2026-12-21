/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The colour folder icons take from the theme colour: a soft version of it, never the exact
 * colour. Colourless themes (white, black, grey) give a neutral grey folder.
 */
object FolderTint {
    private const val NEUTRAL_NIGHT = 0xFFD1D1D1.toInt()
    private const val NEUTRAL_DAY = 0xFF8E8E8E.toInt()
    private const val COLOURLESS_BELOW = 0.14f
    private const val MAX_SATURATION = 0.5f
    private const val LIGHTNESS_NIGHT = 0.72f
    private const val LIGHTNESS_DAY = 0.58f

    fun soften(themeColor: Int, night: Boolean): Int {
        val r = (themeColor shr 16 and 0xFF) / 255f
        val g = (themeColor shr 8 and 0xFF) / 255f
        val b = (themeColor and 0xFF) / 255f
        val high = max(r, max(g, b))
        val low = min(r, min(g, b))
        val lightness = (high + low) / 2f
        val delta = high - low
        val saturation = if (delta == 0f) 0f else delta / (1f - abs(2f * lightness - 1f))
        if (saturation < COLOURLESS_BELOW) {
            return if (night) NEUTRAL_NIGHT else NEUTRAL_DAY
        }
        val hue = when (high) {
            r -> ((g - b) / delta).mod(6f)
            g -> (b - r) / delta + 2f
            else -> (r - g) / delta + 4f
        } * 60f
        return hslToRgb(hue, min(saturation, MAX_SATURATION), if (night) LIGHTNESS_NIGHT else LIGHTNESS_DAY)
    }

    private fun hslToRgb(hue: Float, saturation: Float, lightness: Float): Int {
        val c = (1f - abs(2f * lightness - 1f)) * saturation
        val x = c * (1f - abs((hue / 60f).mod(2f) - 1f))
        val m = lightness - c / 2f
        val (r, g, b) = when ((hue / 60f).toInt() % 6) {
            0 -> Triple(c, x, 0f)
            1 -> Triple(x, c, 0f)
            2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c)
            4 -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        fun channel(value: Float) = ((value + m) * 255f).roundToInt().coerceIn(0, 255)
        return 0xFF shl 24 or (channel(r) shl 16) or (channel(g) shl 8) or channel(b)
    }
}
