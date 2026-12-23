/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryRulesTest {
    @Test
    fun backIsOfferedWheneverSystemBackStaysInTheApp() {
        assertFalse(HistoryRules.canGoBack(false, false, false))
        assertTrue(HistoryRules.canGoBack(true, false, false))
        assertTrue(HistoryRules.canGoBack(false, true, false))
        assertTrue(HistoryRules.canGoBack(false, false, true))
    }

    @Test
    fun forwardGoesBackIntoTheFolderThatWasLeft() {
        assertEquals("c", HistoryRules.forward(listOf("a", "b", "c"), 1))
    }

    @Test
    fun thereIsNoForwardFromTheDeepestFolder() {
        assertNull(HistoryRules.forward(listOf("a", "b"), 1))
    }
}
