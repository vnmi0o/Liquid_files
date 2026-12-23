/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.folderstyle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderIconSearchTest {
    private fun matches(query: String): Boolean =
        FolderIconSearch.matches(query, "Work", "briefcase job office")

    @Test
    fun matchesTheStartOfAWordInTheNameOrKeywords() {
        assertTrue(matches("wor"))
        assertTrue(matches("Brief"))
        assertTrue(matches("  office "))
        assertFalse(matches("ork"))
    }

    @Test
    fun everyWordHasToMatch() {
        assertTrue(matches("job off"))
        assertFalse(matches("job music"))
    }

    @Test
    fun nothingTypedMatchesEverything() {
        assertTrue(matches(""))
        assertTrue(matches("   "))
    }

    @Test
    fun keysAreUniqueAndCanBeStored() {
        val keys = FolderIcon.entries.map { it.key }
        assertEquals(keys.size, keys.toSet().size)
        assertTrue(keys.all { key -> key.none { it in ";=|" } })
    }
}
