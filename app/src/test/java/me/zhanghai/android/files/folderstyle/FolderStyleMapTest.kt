/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.folderstyle

import org.junit.Assert.assertEquals
import org.junit.Test

class FolderStyleMapTest {
    private val red = FolderStyle(mapOf(FolderStyle.COLOR to "red"))
    private val blue = FolderStyle(mapOf(FolderStyle.COLOR to "blue"))

    @Test
    fun storedStylesReadBackWithAnyPathAndUnknownAttributes() {
        val styles = mapOf(
            "/a/b|c;d=e" to FolderStyle(mapOf(FolderStyle.COLOR to "red", "icon" to "star"))
        )
        assertEquals(styles, FolderStyleMap.decode(FolderStyleMap.encode(styles)))
    }

    @Test
    fun clearingTheColorKeepsOtherAttributes() {
        val styles = mapOf("/a" to FolderStyle(mapOf(FolderStyle.COLOR to "red", "icon" to "star")))
        assertEquals(
            mapOf("/a" to FolderStyle(mapOf("icon" to "star"))),
            FolderStyleMap.set(styles, listOf("/a"), FolderStyle.COLOR, null)
        )
        assertEquals(
            emptyMap<String, FolderStyle>(),
            FolderStyleMap.set(mapOf("/a" to red), listOf("/a"), FolderStyle.COLOR, null)
        )
    }

    @Test
    fun aRenameTakesTheFoldersInsideButNotNamesakes() {
        val styles = mapOf("/a" to red, "/a/x" to blue, "/ab" to blue)
        assertEquals(
            mapOf("/c" to red, "/c/x" to blue, "/ab" to blue),
            FolderStyleMap.moved(styles, "/a", "/c", true)
        )
    }

    @Test
    fun aRenameDropsWhatWasRememberedAtTheNewName() {
        assertEquals(
            emptyMap<String, FolderStyle>(),
            FolderStyleMap.moved(mapOf("/b" to red), "/a", "/b", true)
        )
    }

    @Test
    fun aMergeKeepsTheTargetsOwnStyle() {
        assertEquals(
            mapOf("/b" to blue),
            FolderStyleMap.moved(mapOf("/a" to red, "/b" to blue), "/a", "/b", false)
        )
    }

    @Test
    fun movingOntoItselfChangesNothing() {
        val styles = mapOf("/a" to red)
        assertEquals(styles, FolderStyleMap.moved(styles, "/a", "/a", true))
    }

    @Test
    fun deletingForgetsTheFolderAndItsContents() {
        val styles = mapOf("/a" to red, "/a/x" to blue, "/ab" to blue)
        assertEquals(mapOf("/ab" to blue), FolderStyleMap.removed(styles, "/a"))
    }

    @Test
    fun choosingAnIconKeepsTheColour() {
        val styles = FolderStyleMap.set(mapOf("/a" to red), listOf("/a"), FolderStyle.ICON, "star")
        assertEquals("red", styles.getValue("/a").color)
        assertEquals("star", styles.getValue("/a").icon)
    }
}
