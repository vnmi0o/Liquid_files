/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSizesTest {
    @Test
    fun sizeIsAppPlusDataWithoutCountingCacheTwice() {
        val entry = AppEntry("a", "A", 10, AppUsage(100, 50, 20))
        assertEquals(150L, entry.sizeBytes)
        assertEquals(30L, entry.usage!!.dataWithoutCacheBytes)
    }

    @Test
    fun sizeIsTheApkWithoutUsageAccess() {
        assertEquals(10L, AppEntry("a", "A", 10).sizeBytes)
    }

    @Test
    fun cacheLargerThanDataLeavesNoNegativeData() {
        assertEquals(0L, AppUsage(1, 5, 8).dataWithoutCacheBytes)
    }

    @Test
    fun biggestFirstThenByName() {
        val entries = listOf(
            AppEntry("c", "beta", 5),
            AppEntry("b", "Alpha", 5),
            AppEntry("a", "Zed", 1, AppUsage(2, 7, 0)),
            AppEntry("d", "alpha", 5)
        )
        assertEquals(
            listOf("a", "b", "d", "c"),
            entries.sortedWith(AppSizes.order).map { it.packageName }
        )
    }

    @Test
    fun listsUserAppsUpdatedSystemAppsAndLaunchableOnes() {
        assertTrue(AppSizes.isListed(0, false))
        assertTrue(AppSizes.isListed(AppSizes.FLAG_SYSTEM, true))
        assertTrue(
            AppSizes.isListed(AppSizes.FLAG_SYSTEM or AppSizes.FLAG_UPDATED_SYSTEM_APP, false)
        )
        assertFalse(AppSizes.isListed(AppSizes.FLAG_SYSTEM, false))
    }
}
