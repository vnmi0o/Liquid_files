/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CategoryClassifierTest {
    private fun classify(type: String?) = CategoryClassifier.classify(type)

    @Test
    fun media_isClassifiedByPrefix() {
        assertEquals(StorageCategory.IMAGES, classify("image/jpeg"))
        assertEquals(StorageCategory.VIDEOS, classify("video/mp4"))
        assertEquals(StorageCategory.AUDIO, classify("audio/mpeg"))
    }

    @Test
    fun archives_areRecognised() {
        assertEquals(StorageCategory.ARCHIVES, classify("application/zip"))
        assertEquals(StorageCategory.ARCHIVES, classify("application/x-7z-compressed"))
        assertEquals(StorageCategory.ARCHIVES, classify("application/vnd.rar"))
    }

    @Test
    fun documents_areRecognised() {
        assertEquals(StorageCategory.DOCUMENTS, classify("application/pdf"))
        assertEquals(StorageCategory.DOCUMENTS, classify("text/plain"))
        assertEquals(
            StorageCategory.DOCUMENTS,
            classify("application/vnd.openxmlformats-officedocument.wordprocessingml.document")
        )
        assertEquals(StorageCategory.DOCUMENTS, classify("application/vnd.ms-excel"))
    }

    @Test
    fun caseAndWhitespace_areIgnored() {
        assertEquals(StorageCategory.IMAGES, classify("  IMAGE/PNG "))
    }

    @Test
    fun installers_areRecognisedByNameWhateverTheType() {
        for (path in listOf("/a/x.apk", "/a/x.APKS", "/a/x.xapk", "/a/x.apkm")) {
            assertEquals(
                StorageCategory.INSTALLERS, CategoryClassifier.classify("application/zip", path)
            )
            assertEquals(StorageCategory.INSTALLERS, CategoryClassifier.classify(null, path))
        }
        assertEquals(
            StorageCategory.ARCHIVES, CategoryClassifier.classify("application/zip", "/a/apk.zip")
        )
        assertNull(CategoryClassifier.classify(null, "/a/apk"))
    }

    @Test
    fun unknownOrMissing_hasNoCategory() {
        assertNull(classify(null))
        assertNull(classify(""))
        assertNull(classify("application/vnd.android.package-archive"))
        assertNull(classify("application/octet-stream"))
    }
}
