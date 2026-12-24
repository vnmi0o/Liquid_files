/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.provider

import me.zhanghai.android.files.provider.linux.isInOwnData
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class OwnDataTest {
    private val own = listOf(File("/data/user/0/app"), File("/data/data/app"))

    @Test
    fun ownFilesAreRecognised() {
        assertTrue(isInOwnData(File("/data/user/0/app/cache/scan/1.jpg"), own))
        assertTrue(isInOwnData(File("/data/data/app/files"), own))
    }

    @Test
    fun otherFilesAreNot() {
        assertFalse(isInOwnData(File("/data/user/0/app2/cache"), own))
        assertFalse(isInOwnData(File("/data/user/0/app/../other/file"), own))
        assertFalse(isInOwnData(File("/system/build.prop"), own))
    }
}
