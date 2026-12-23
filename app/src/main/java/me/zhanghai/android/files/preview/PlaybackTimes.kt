/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.preview

import java.util.Locale

/** The two times of a progress bar, in whole seconds so that they change together. */
object PlaybackTimes {
    fun elapsedSeconds(positionMillis: Long, durationMillis: Long): Long {
        val position = positionMillis.coerceAtLeast(0)
        return if (durationMillis > 0) {
            position.coerceAtMost(durationMillis) / 1000
        } else {
            position / 1000
        }
    }

    fun remainingSeconds(positionMillis: Long, durationMillis: Long): Long =
        (durationMillis / 1000 - elapsedSeconds(positionMillis, durationMillis))
            .coerceAtLeast(0)

    /** When to look again, so that the times change soon after their second does. */
    fun tickDelayMillis(positionMillis: Long, maxMillis: Long): Long =
        (1000 - positionMillis.coerceAtLeast(0) % 1000 + 15).coerceAtMost(maxMillis)

    fun format(seconds: Long, locale: Locale = Locale.getDefault()): String {
        val hours = seconds / 3600
        val minutes = seconds / 60 % 60
        return if (hours > 0) {
            String.format(locale, "%d:%02d:%02d", hours, minutes, seconds % 60)
        } else {
            String.format(locale, "%d:%02d", minutes, seconds % 60)
        }
    }
}
