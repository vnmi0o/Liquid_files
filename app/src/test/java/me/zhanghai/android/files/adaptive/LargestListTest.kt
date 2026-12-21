/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import org.junit.Assert.assertEquals
import org.junit.Test

class LargestListTest {
    private fun file(path: String, size: Long) = LargeFile(path, size)

    @Test
    fun sortsBiggestFirst() {
        val result = LargestList.top(listOf(file("/a", 1), file("/b", 3), file("/c", 2)), 10)
        assertEquals(listOf("/b", "/c", "/a"), result.map { it.path })
    }

    @Test
    fun limit_keepsTheBiggest() {
        val result = LargestList.top(listOf(file("/a", 1), file("/b", 3), file("/c", 2)), 2)
        assertEquals(listOf("/b", "/c"), result.map { it.path })
    }

    @Test
    fun samePath_appearsOnce() {
        val result = LargestList.top(listOf(file("/a", 5), file("/a", 5), file("/b", 4)), 10)
        assertEquals(listOf("/a", "/b"), result.map { it.path })
    }

    @Test
    fun samePath_keepsTheLargestCopy() {
        val result = LargestList.top(listOf(file("/a", 1), file("/a", 9), file("/b", 5)), 10)
        assertEquals(listOf(file("/a", 9), file("/b", 5)), result)
    }

    @Test
    fun nonPositiveLimit_isEmpty() {
        assertEquals(emptyList<LargeFile>(), LargestList.top(listOf(file("/a", 1)), 0))
        assertEquals(emptyList<LargeFile>(), LargestList.top(listOf(file("/a", 1)), -3))
    }

    @Test
    fun noFiles_isEmpty() {
        assertEquals(emptyList<LargeFile>(), LargestList.top(emptyList(), 5))
    }
}
