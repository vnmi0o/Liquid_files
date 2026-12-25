/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HiddenPathsTest {
    @Test
    fun dotFolder_isHidden() {
        assertTrue(HiddenPaths.isHidden("/storage/emulated/0/.hidden/a.jpg"))
        assertTrue(HiddenPaths.isHidden("/storage/emulated/0/DCIM/.thumbnails/x.jpg"))
    }

    @Test
    fun onlyDotNamesBelowTheRootCount() {
        val root = "/storage/emulated/0/.a"
        assertFalse(HiddenPaths.isHiddenBelow(root, root))
        assertFalse(HiddenPaths.isHiddenBelow("$root/b/c.txt", root))
        assertTrue(HiddenPaths.isHiddenBelow("$root/.b/c.txt", root))
        assertTrue(HiddenPaths.isHiddenBelow("$root/b/.c", "$root/"))
        // Elsewhere, the whole path counts.
        assertTrue(HiddenPaths.isHiddenBelow("/storage/emulated/0/.ab/c.txt", root))
        assertFalse(HiddenPaths.isHiddenBelow("/storage/emulated/0/b/c.txt", root))
        assertTrue(HiddenPaths.isHiddenBelow("/.b", "/"))
    }

    @Test
    fun dotFileAtLeaf_isHidden() {
        assertTrue(HiddenPaths.isHidden("/storage/emulated/0/Pictures/.a"))
    }

    @Test
    fun normalPath_isNotHidden() {
        assertFalse(HiddenPaths.isHidden("/storage/emulated/0/DCIM/Camera/IMG_0001.jpg"))
        assertFalse(HiddenPaths.isHidden("/storage/emulated/0/Download/a.b.pdf"))
    }

    @Test
    fun dotsAndSlashesInOddPlaces() {
        assertTrue(HiddenPaths.isHidden(".a/b"))
        assertTrue(HiddenPaths.isHidden("/a//.b"))
        assertTrue(HiddenPaths.isHidden("/sdcard//Android//data/com.x"))
        assertFalse(HiddenPaths.isHidden("/a./b.c/d."))
        assertFalse(HiddenPaths.isHidden("/sdcard/AndroidX/data/a"))
    }

    @Test
    fun appPrivatePaths_areHidden() {
        assertTrue(HiddenPaths.isHidden("/storage/emulated/0/Android/data/com.x/files/a.txt"))
        assertTrue(HiddenPaths.isHidden("/sdcard/Android/obb/com.x/main.obb"))
        assertFalse(HiddenPaths.isHidden("/storage/emulated/0/Android/media/com.x/a.jpg"))
        assertFalse(HiddenPaths.isHidden("/storage/emulated/0/Documents/Android/data/n.txt"))
    }
}
