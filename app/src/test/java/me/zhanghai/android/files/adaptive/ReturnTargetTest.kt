package me.zhanghai.android.files.adaptive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReturnTargetTest {
    @Test
    fun consumeReturnsTabOnceAndDisarms() {
        val target = ReturnTarget<String>()
        target.arm(7, "/a")
        assertTrue(target.isArmed)
        assertEquals(7, target.consume())
        assertFalse(target.isArmed)
        assertEquals(ReturnTarget.NO_TAB, target.consume())
    }

    @Test
    fun staysArmedWhileTheTargetFolderShows() {
        val target = ReturnTarget<String>()
        target.arm(7, "/a")
        target.onPathChanged("/a")
        target.onPathChanged("/a")
        assertTrue(target.isArmed)
    }

    @Test
    fun staleOldPathBeforeTargetDoesNotDisarm() {
        val target = ReturnTarget<String>()
        target.arm(7, "/a")
        target.onPathChanged("/old")
        assertTrue(target.isArmed)
        target.onPathChanged("/a")
        assertTrue(target.isArmed)
    }

    @Test
    fun movingToAnotherFolderAfterTargetDisarms() {
        val target = ReturnTarget<String>()
        target.arm(7, "/a")
        target.onPathChanged("/a")
        target.onPathChanged("/a/b")
        assertFalse(target.isArmed)
    }

    @Test
    fun unknownTargetTakesTheFirstPath() {
        val target = ReturnTarget<String>()
        target.arm(7, null)
        target.onPathChanged("/default")
        assertTrue(target.isArmed)
        target.onPathChanged("/default")
        assertTrue(target.isArmed)
        target.onPathChanged("/other")
        assertFalse(target.isArmed)
    }

    @Test
    fun clearDisarms() {
        val target = ReturnTarget<String>()
        target.arm(7, "/a")
        target.clear()
        assertFalse(target.isArmed)
    }
}
