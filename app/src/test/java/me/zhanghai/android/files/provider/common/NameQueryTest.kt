/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.provider.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NameQueryTest {
    @Test
    fun spacesLeftByTheKeyboardDoNotCount() {
        assertTrue(NameQuery("camera ").matches("Camera"))
        assertTrue(NameQuery("Study material ").matches("study material"))
        assertTrue(NameQuery("  study   material").matches("Study Material"))
        assertTrue(NameQuery(" ").isEmpty)
    }

    @Test
    fun wordsMatchInAnyOrderButAllAreNeeded() {
        assertTrue(NameQuery("material study").matches("study_material.pdf"))
        assertFalse(NameQuery("study material").matches("study notes"))
    }

    @Test
    fun closerNamesRankFirst() {
        val query = NameQuery("study material ")
        assertEquals(
            listOf(0, 1, 2, 3),
            listOf("Study material", "study material 2", "my study material", "material to study")
                .map { query.rank(it) }
        )
    }
}
