package me.zhanghai.android.files.adaptive

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TapReselectTest {
    @Test
    fun tapOnSelectedTabReselects() {
        val tap = TapReselect(10f)
        tap.onDown(100f, 100f, 1, 1)
        assertTrue(tap.onUp(104f, 98f))
        assertFalse(tap.onUp(104f, 98f))
    }

    @Test
    fun tapOnAnotherTabOrOffBarDoesNot() {
        val tap = TapReselect(10f)
        tap.onDown(100f, 100f, 2, 1)
        assertFalse(tap.onUp(100f, 100f))
        tap.onDown(100f, 100f, -1, -1)
        assertFalse(tap.onUp(100f, 100f))
    }

    @Test
    fun dragAwayAndBackDoesNotReselect() {
        val tap = TapReselect(10f)
        tap.onDown(100f, 100f, 1, 1)
        tap.onMove(160f, 100f)
        assertFalse(tap.onUp(100f, 100f))
    }

    @Test
    fun cancelDisarms() {
        val tap = TapReselect(10f)
        tap.onDown(100f, 100f, 1, 1)
        tap.onCancel()
        assertFalse(tap.onUp(100f, 100f))
    }
}
