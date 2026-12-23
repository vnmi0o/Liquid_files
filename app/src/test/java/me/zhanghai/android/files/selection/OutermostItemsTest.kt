/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.selection

import org.junit.Assert.assertEquals
import org.junit.Test

class OutermostItemsTest {
    private fun outermost(vararg paths: String) =
        OutermostItems.of(paths.toList()) { path ->
            path.substringBeforeLast('/', "").takeIf { it.isNotEmpty() }
        }

    @Test
    fun itemsInsideASelectedFolder_goAlongWithIt() {
        assertEquals(
            listOf("/a/b", "/c.txt"), outermost("/a/b", "/a/b/d.txt", "/a/b/e/f.txt", "/c.txt")
        )
    }

    @Test
    fun siblingsAndSimilarNames_areKept() {
        assertEquals(
            listOf("/a/b", "/a/bc", "/a/b.txt"), outermost("/a/b", "/a/bc", "/a/b.txt")
        )
    }
}
