/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import me.zhanghai.android.files.ui.GrowthDiff.Run
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GrowthDiffTest {
    private fun runs(shorter: String, longer: String): List<Run>? =
        GrowthDiff.missingRuns(shorter.length, longer.length) { a, b -> shorter[a] == longer[b] }

    @Test
    fun findsWhatWasAdded() {
        assertEquals(listOf(Run(0, 1), Run(2, 2), Run(5, 1)), runs("bef", "abcdexf"))
    }

    @Test
    fun equalListsHaveNoRuns() {
        assertEquals(emptyList<Run>(), runs("abc", "abc"))
        assertEquals(listOf(Run(0, 3)), runs("", "abc"))
    }

    @Test
    fun anythingElseIsNotGrowth() {
        assertNull(runs("abc", "ab"))
        assertNull(runs("ba", "abc"))
        assertNull(runs("abd", "abcc"))
    }

    @Test
    fun insertingTheRunsInOrderRebuildsTheList() {
        val shorter = "acegh"
        val longer = "abbcdefghi"
        val result = StringBuilder(shorter)
        for ((position, count) in runs(shorter, longer)!!) {
            result.insert(position, longer.substring(position, position + count))
        }
        assertEquals(longer, result.toString())
    }
}
