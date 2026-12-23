/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.preview

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class PlaybackTimesTest {
    @Test
    fun elapsedAndRemainingAddUpToTheDuration() {
        for (position in listOf(0L, 999L, 1000L, 30500L, 61999L)) {
            assertEquals(
                61L,
                PlaybackTimes.elapsedSeconds(position, 61999) +
                    PlaybackTimes.remainingSeconds(position, 61999)
            )
        }
    }

    @Test
    fun positionStaysWithinTheDuration() {
        assertEquals(0L, PlaybackTimes.elapsedSeconds(-5, 10000))
        assertEquals(10L, PlaybackTimes.elapsedSeconds(20000, 10000))
        assertEquals(0L, PlaybackTimes.remainingSeconds(20000, 10000))
    }

    @Test
    fun unknownDurationHasNothingRemaining() {
        assertEquals(5L, PlaybackTimes.elapsedSeconds(5000, 0))
        assertEquals(20L, PlaybackTimes.elapsedSeconds(20000, -1))
        assertEquals(0L, PlaybackTimes.remainingSeconds(5000, 0))
    }

    @Test
    fun hoursShowOnlyWhenThereAreSome() {
        assertEquals("0:07", PlaybackTimes.format(7, Locale.ROOT))
        assertEquals("12:05", PlaybackTimes.format(725, Locale.ROOT))
        assertEquals("1:00:09", PlaybackTimes.format(3609, Locale.ROOT))
    }

    @Test
    fun ticksJustAfterTheNextSecond() {
        assertEquals(250L, PlaybackTimes.tickDelayMillis(0, 250))
        assertEquals(115L, PlaybackTimes.tickDelayMillis(1900, 250))
        assertEquals(16L, PlaybackTimes.tickDelayMillis(1999, 250))
        assertEquals(250L, PlaybackTimes.tickDelayMillis(2000, 250))
    }
}
