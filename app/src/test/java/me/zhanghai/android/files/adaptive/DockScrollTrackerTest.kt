/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import me.zhanghai.android.files.adaptive.DockScrollTracker.Action
import org.junit.Assert.assertEquals
import org.junit.Test

class DockScrollTrackerTest {
    private fun tracker(startY: Float = 1000f) =
        DockScrollTracker(50f).also { it.onDown(startY) }

    @Test
    fun smallMoveDoesNothing() {
        assertEquals(Action.NONE, tracker().onMove(970f))
    }

    @Test
    fun dragUpPastThresholdCollapses() {
        val t = tracker()
        assertEquals(Action.NONE, t.onMove(960f))
        assertEquals(Action.COLLAPSE, t.onMove(940f))
    }

    @Test
    fun dragDownPastThresholdExpands() {
        val t = tracker()
        assertEquals(Action.EXPAND, t.onMove(1060f))
    }

    @Test
    fun changingDirectionStartsCountingAgain() {
        val t = tracker()
        assertEquals(Action.NONE, t.onMove(960f))
        assertEquals(Action.NONE, t.onMove(990f))
        assertEquals(Action.EXPAND, t.onMove(1020f))
    }

    @Test
    fun counterRestartsAfterAnAction() {
        val t = tracker()
        assertEquals(Action.COLLAPSE, t.onMove(940f))
        assertEquals(Action.NONE, t.onMove(920f))
        assertEquals(Action.COLLAPSE, t.onMove(890f))
    }

    @Test
    fun newGestureForgetsTheOldOne() {
        val t = tracker()
        assertEquals(Action.NONE, t.onMove(960f))
        t.onDown(500f)
        assertEquals(Action.NONE, t.onMove(470f))
    }
}
