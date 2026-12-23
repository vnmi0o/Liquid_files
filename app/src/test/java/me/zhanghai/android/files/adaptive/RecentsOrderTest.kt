/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import org.junit.Assert.assertEquals
import org.junit.Test

class RecentsOrderTest {
    private val places = mapOf("/new" to 0, "/visited" to 1, "/old" to 2)

    private fun sort(isNewestFirst: Boolean, vararg paths: String) =
        paths.toList().sortedWith(RecentsOrder.comparator(places, isNewestFirst) { it })

    @Test
    fun newestFirst_followsTheHistory() {
        assertEquals(
            listOf("/new", "/visited", "/old", "/unknown"),
            sort(true, "/unknown", "/old", "/new", "/visited")
        )
    }

    @Test
    fun oldestFirst_isTheReverse() {
        assertEquals(listOf("/old", "/visited", "/new"), sort(false, "/new", "/old", "/visited"))
    }
}
