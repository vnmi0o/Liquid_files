/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.openwith

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OpenWithCategoryTest {
    @Test
    fun mediaTypes_haveTheirOwnCategory() {
        assertEquals(OpenWithCategory.AUDIO, OpenWithCategory.of("audio/mpeg"))
        assertEquals(OpenWithCategory.VIDEO, OpenWithCategory.of("video/mp4"))
        assertEquals(OpenWithCategory.IMAGE, OpenWithCategory.of("image/jpeg"))
    }

    @Test
    fun everyOfferedDocumentType_isADocument() {
        for (type in OpenWithCategory.DOCUMENT.queryTypes) {
            assertEquals(type, OpenWithCategory.DOCUMENT, OpenWithCategory.of(type))
        }
    }

    @Test
    fun otherTypes_haveNoDefaultApp() {
        assertNull(OpenWithCategory.of("application/vnd.android.package-archive"))
        assertNull(OpenWithCategory.of("application/zip"))
        assertNull(OpenWithCategory.of("inode/directory"))
        assertNull(OpenWithCategory.of(null))
    }
}
