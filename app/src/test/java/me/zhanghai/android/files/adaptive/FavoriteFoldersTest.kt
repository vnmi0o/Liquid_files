/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import org.junit.Assert.assertEquals
import org.junit.Test

class FavoriteFoldersTest {
    private fun favorites(vararg paths: String) = paths.map { FavoriteFolder(it) }

    @Test
    fun addsNewPathsAfterTheExistingOnes() {
        assertEquals(
            favorites("/a", "/b", "/c"),
            FavoriteList.merge(favorites("/a"), listOf("/b", "/c"))
        )
    }

    @Test
    fun ignoresPathsThatAreAlreadyFavorites() {
        assertEquals(
            favorites("/a", "/b"),
            FavoriteList.merge(favorites("/a", "/b"), listOf("/b", "/a"))
        )
    }

    @Test
    fun collapsesDuplicatesInTheInput() {
        assertEquals(
            favorites("/a"),
            FavoriteList.merge(emptyList(), listOf("/a", "/a", "/a"))
        )
    }

    @Test
    fun nothingToAddKeepsTheList() {
        assertEquals(favorites("/a"), FavoriteList.merge(favorites("/a"), emptyList()))
    }
}
