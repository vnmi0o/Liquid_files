/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchResultsTest {
    @Test
    fun confirmedProvisionalResultsKeepTheirPlaceAndAppearOnce() {
        val results = SearchResults<String>()
        results.addProvisional("/a", "a")
        results.addProvisional("/b", "b")
        results.addProvisional("/a", "a")
        assertFalse(results.confirm("/c"))
        results.add("c")
        assertTrue(results.confirm("/b"))
        assertTrue(results.confirm("/a"))

        assertEquals(listOf("a", "b", "c"), results.confirmed())
    }

    @Test
    fun provisionalResultsTheWalkNeverFoundAreDropped() {
        val results = SearchResults<String>()
        results.addProvisional("/stale", "stale")
        results.addProvisional("/a", "a")
        assertEquals(listOf("stale", "a"), results.snapshot())
        results.confirm("/a")

        assertEquals(listOf("a"), results.confirmed())
    }

    @Test
    fun overlappingWalksListEachResultOnce() {
        val results = SearchResults<String>()
        results.addProvisional("/a", "a")
        repeat(2) {
            for (key in listOf("/a", "/b")) {
                if (!results.confirm(key)) {
                    results.add(key.substring(1))
                }
            }
        }

        assertEquals(listOf("a", "b"), results.confirmed())
    }

    @Test
    fun resultsFromTheWalkAloneAreNeverMerged() {
        val results = SearchResults<String>()
        results.add("same")
        results.add("same")

        assertEquals(listOf("same", "same"), results.confirmed())
    }

    @Test
    fun candidatesStayBelowTheDirectoryAndFollowTheWalkOrder() {
        val root = "/storage/emulated/0"
        val paths = listOf(
            "$root/Android/media/x.jpg",
            "$root/Other/x.jpg",
            "$root/DCIM/Camera/x.jpg",
            "$root/x.jpg",
            "$root/DCIM/x.jpg",
            "$root/.cache/x.jpg",
            "$root/x.jpg",
            "/storage/emulated/0x/x.jpg",
            root
        )

        assertEquals(
            listOf(
                "$root/DCIM/x.jpg",
                "$root/DCIM/Camera/x.jpg",
                "$root/x.jpg",
                "$root/Other/x.jpg",
                "$root/.cache/x.jpg",
                "$root/Android/media/x.jpg"
            ),
            SearchCandidates.order(paths, root)
        )
    }
}
