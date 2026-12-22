/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivatePathsTest {
    private val root = "/storage/emulated/0"

    @Test
    fun hiddenAlbumFolderAndEverythingInIt_isPrivate() {
        assertTrue(PrivatePaths.isPrivate("$root/Pictures/hiddenAlbum"))
        assertTrue(PrivatePaths.isPrivate("$root/Pictures/hiddenAlbum/a/b/c.jpg"))
        assertTrue(PrivatePaths.isPrivate("$root/pictures/HIDDENALBUM/x"))
    }

    @Test
    fun hiddenAlbumFiles_arePrivateAnywhere() {
        assertTrue(PrivatePaths.isPrivate("$root/Download/x.hnhgp"))
        assertTrue(PrivatePaths.isPrivate("$root/Download/x.HNHGP"))
    }

    @Test
    fun ordinaryAndDotPaths_areNotPrivate() {
        assertFalse(PrivatePaths.isPrivate("$root/Pictures"))
        assertFalse(PrivatePaths.isPrivate("$root/Pictures/hiddenAlbum2/a.jpg"))
        assertFalse(PrivatePaths.isPrivate("$root/Documents/hiddenAlbum"))
        assertFalse(PrivatePaths.isPrivate("$root/.stfolder/a.txt"))
    }
}
