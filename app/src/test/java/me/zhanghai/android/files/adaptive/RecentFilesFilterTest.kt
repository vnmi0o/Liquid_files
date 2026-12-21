/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentFilesFilterTest {
    private fun visible(path: String) = RecentFilesFilter.isUserVisible(path)

    @Test
    fun ordinaryFiles_areVisible() {
        assertTrue(visible("/storage/emulated/0/Download/report.pdf"))
        assertTrue(visible("/storage/emulated/0/DCIM/Camera/IMG_0001.jpg"))
    }

    @Test
    fun dotFile_isHidden() {
        assertFalse(visible("/storage/emulated/0/Pictures/.nomedia"))
    }

    @Test
    fun fileInsideDotFolder_isHidden() {
        assertFalse(visible("/storage/emulated/0/.thumbnails/a.jpg"))
    }

    @Test
    fun trashedMedia_isHidden() {
        assertFalse(visible("/storage/emulated/0/DCIM/Camera/.trashed-1700000000-IMG_0001.jpg"))
    }

    @Test
    fun otherAppsPrivateData_isHidden() {
        assertFalse(visible("/storage/emulated/0/Android/data/com.example/files/log.txt"))
        assertFalse(visible("/storage/emulated/0/Android/obb/com.example/main.obb"))
    }

    @Test
    fun otherVolumesAndSdcardAlias_areCovered() {
        assertFalse(visible("/storage/1234-ABCD/Android/data/com.example/a.txt"))
        assertFalse(visible("/sdcard/Android/obb/com.example/main.obb"))
    }

    @Test
    fun androidMedia_staysVisible() {
        assertTrue(visible("/storage/emulated/0/Android/media/com.whatsapp/WhatsApp/Media/a.jpg"))
    }

    @Test
    fun folderNamedAndroidElsewhere_isNotSpecial() {
        assertTrue(visible("/storage/emulated/0/Documents/Android/data/notes.txt"))
    }
}
