/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import org.junit.Assert.assertEquals
import org.junit.Test

class RecentSearchListTest {
    @Test
    fun theLatestSearchComesFirst() {
        assertEquals(listOf("b", "a"), RecentSearchList.add(listOf("a"), "b"))
    }

    @Test
    fun aSearchIsListedOnceWhateverItsCase() {
        assertEquals(
            listOf("Camera", "a"), RecentSearchList.add(listOf("a", "camera"), " Camera ")
        )
    }

    @Test
    fun blankSearchesAreNotKept() {
        assertEquals(listOf("a"), RecentSearchList.add(listOf("a"), "  "))
    }

    @Test
    fun theOldestSearchesAreDropped() {
        val full = (1..RecentSearchList.MAX_SIZE).map { "$it" }
        assertEquals(
            listOf("new") + full.dropLast(1), RecentSearchList.add(full, "new")
        )
    }

    @Test
    fun theListSurvivesBeingStored() {
        val queries = listOf("study material", "a.txt")
        assertEquals(queries, RecentSearchList.decode(RecentSearchList.encode(queries)))
        assertEquals(emptyList<String>(), RecentSearchList.decode(null))
        assertEquals(emptyList<String>(), RecentSearchList.decode(""))
    }
}
