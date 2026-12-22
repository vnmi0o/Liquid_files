/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SiblingNamesTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun aNameInTheSameFolderIsTaken() {
        val file = folder.newFile("a.jpg")
        folder.newFile("b.txt")

        assertTrue(SiblingNames.isRenameTaken(file, "b.txt"))
        assertFalse(SiblingNames.isRenameTaken(file, "c.jpg"))
    }

    @Test
    fun aNameInAnotherFolderIsFree() {
        val file = folder.newFile("a.jpg")
        File(folder.newFolder("other"), "b.jpg").createNewFile()

        assertFalse(SiblingNames.isRenameTaken(file, "b.jpg"))
    }

    @Test
    fun onlyTheCaseMayChange() {
        val file = folder.newFile("a.jpg")

        assertFalse(SiblingNames.isRenameTaken(file, "A.JPG"))
    }

    @Test
    fun commonFolderNeedsOneFolder() {
        val parent = { path: String -> path.substringBeforeLast('/') }

        assertEquals("/x", SiblingNames.commonFolder(listOf("/x/a", "/x/b"), parent))
        assertNull(SiblingNames.commonFolder(listOf("/x/a", "/y/b"), parent))
    }
}
