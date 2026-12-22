/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CategorySelectionTest {
    @Test
    fun mediaCategoriesMatchByMimePrefix() {
        assertEquals("mime_type LIKE 'image/%'", CategoryClassifier.selection(StorageCategory.IMAGES))
        assertEquals("mime_type LIKE 'video/%'", CategoryClassifier.selection(StorageCategory.VIDEOS))
        assertEquals("mime_type LIKE 'audio/%'", CategoryClassifier.selection(StorageCategory.AUDIO))
    }

    @Test
    fun archivesListEveryArchiveType() {
        val selection = CategoryClassifier.selection(StorageCategory.ARCHIVES)!!
        assertTrue(selection.startsWith("mime_type IN ("))
        assertTrue("'application/zip'" in selection)
        assertTrue("'application/x-7z-compressed'" in selection)
    }

    @Test
    fun installersMatchByNameAndAreLeftOutOfArchives() {
        val installers = CategoryClassifier.selection(StorageCategory.INSTALLERS)!!
        assertTrue("_data LIKE '%.apk'" in installers)
        assertTrue("_data LIKE '%.xapk'" in installers)
        assertTrue(installers.startsWith("(") && installers.endsWith(")"))
        val archives = CategoryClassifier.selection(StorageCategory.ARCHIVES)!!
        assertTrue(archives.endsWith(" AND NOT $installers"))
    }

    @Test
    fun documentsCoverTextOfficeAndPdf() {
        val selection = CategoryClassifier.selection(StorageCategory.DOCUMENTS)!!
        assertTrue("mime_type LIKE 'text/%'" in selection)
        assertTrue("mime_type LIKE 'application/vnd.openxmlformats-officedocument.%'" in selection)
        assertTrue("'application/pdf'" in selection)
        assertTrue(selection.startsWith("(") && selection.endsWith(")"))
    }

    @Test
    fun appsAndOtherCannotBeListed() {
        assertNull(CategoryClassifier.selection(StorageCategory.APPS))
        assertNull(CategoryClassifier.selection(StorageCategory.OTHER))
    }

    @Test
    fun everyListableCategoryAgreesWithTheClassifier() {
        val samples = mapOf(
            "image/png" to StorageCategory.IMAGES, "video/mp4" to StorageCategory.VIDEOS,
            "audio/mpeg" to StorageCategory.AUDIO, "application/zip" to StorageCategory.ARCHIVES,
            "application/pdf" to StorageCategory.DOCUMENTS, "text/plain" to StorageCategory.DOCUMENTS
        )
        for ((mime, category) in samples) {
            assertEquals(category, CategoryClassifier.classify(mime))
            assertTrue(CategoryClassifier.selection(category) != null)
        }
    }
}
