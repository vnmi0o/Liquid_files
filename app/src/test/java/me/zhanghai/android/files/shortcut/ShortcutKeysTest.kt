/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.shortcut

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShortcutKeysTest {
    @Test
    fun followsItselfAndWhatItIsIn() {
        assertEquals("/b", ShortcutKeys.moved("/a", "/a", "/b"))
        assertEquals("/b/c/d.txt", ShortcutKeys.moved("/a/c/d.txt", "/a", "/b"))
    }

    @Test
    fun ignoresWhatOnlyLooksAlike() {
        assertNull(ShortcutKeys.moved("/ab", "/a", "/c"))
        assertNull(ShortcutKeys.moved("/a", "/a/b", "/c"))
        assertNull(ShortcutKeys.moved("/a", "/a", "/a"))
    }

    @Test
    fun followsRenamesInTurn() {
        val once = ShortcutKeys.moved("/a/f", "/a", "/b")!!
        assertEquals("/c/f", ShortcutKeys.moved(once, "/b", "/c"))
    }

    @Test
    fun givesAnIdThatIsFree() {
        assertEquals("/a", ShortcutKeys.unusedId("/a", listOf("/b")))
        assertEquals("/a#3", ShortcutKeys.unusedId("/a", listOf("/a", "/a#2")))
    }
}
