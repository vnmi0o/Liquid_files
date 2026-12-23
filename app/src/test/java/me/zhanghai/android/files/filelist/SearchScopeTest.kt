/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchScopeTest {
    private val internal = "/storage/emulated/0"
    private val card = "/storage/1234-ABCD"
    private val volumes = listOf(internal, card)

    @Test
    fun aFolderIsSearchedFirstThenEverythingElse() {
        assertEquals(
            listOf(null, internal, card),
            SearchScope.order("$internal/Download", volumes, false)
        )
        assertEquals(listOf(null, card, internal), SearchScope.order("$card/a", volumes, true))
    }

    @Test
    fun aVolumeIsNotSearchedTwice() {
        assertEquals(listOf(null, card), SearchScope.order(internal, volumes, false))
    }

    @Test
    fun otherPlacesAreLeftOnlyForADestination() {
        assertEquals(listOf(null), SearchScope.order(null, volumes, false))
        assertEquals(listOf(null), SearchScope.order("/system", volumes, false))
        assertEquals(listOf(null), SearchScope.order("/storage/emulated/01", volumes, false))
        assertEquals(listOf(internal, card, null), SearchScope.order(null, volumes, true))
    }

    @Test
    fun folderOnlyNeverLeavesTheFolder() {
        assertEquals(
            listOf(null), SearchScope.order("$internal/Download", volumes, false, folderOnly = true)
        )
    }
}
