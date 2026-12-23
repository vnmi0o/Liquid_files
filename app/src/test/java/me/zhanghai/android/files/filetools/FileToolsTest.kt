/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filetools

import me.zhanghai.android.files.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FileToolsTest {
    @Test
    fun imagesAndPdfsHaveTheirOwnTools() {
        val forImages = setOf(R.id.action_images_to_pdf)
        assertEquals(forImages, FileTools.idsFor(listOf("image/jpeg")))
        assertEquals(forImages, FileTools.idsFor(listOf("image/jpeg", "image/png")))
        // There is nothing to merge a single one with.
        assertTrue(FileTools.idsFor(listOf("application/pdf")).isEmpty())
        assertEquals(
            setOf(R.id.action_merge_pdfs),
            FileTools.idsFor(listOf("application/pdf", "application/pdf"))
        )
    }

    @Test
    fun othersAndMixturesHaveNone() {
        assertTrue(FileTools.idsFor(emptyList()).isEmpty())
        assertTrue(FileTools.idsFor(listOf("image/svg+xml")).isEmpty())
        assertTrue(FileTools.idsFor(listOf("image/png", "application/pdf")).isEmpty())
        assertTrue(FileTools.idsFor(List(FileTools.MAX_FILES + 1) { "image/png" }).isEmpty())
    }
}
