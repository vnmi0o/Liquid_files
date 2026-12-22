/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import me.zhanghai.android.files.home.StorageCategory.APPS
import me.zhanghai.android.files.home.StorageCategory.ARCHIVES
import me.zhanghai.android.files.home.StorageCategory.AUDIO
import me.zhanghai.android.files.home.StorageCategory.DOCUMENTS
import me.zhanghai.android.files.home.StorageCategory.IMAGES
import me.zhanghai.android.files.home.StorageCategory.OTHER
import me.zhanghai.android.files.home.StorageCategory.VIDEOS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StorageMathTest {
    private val gb = 1_000_000_000L

    @Test
    fun usedBytes_isTotalMinusFree() {
        assertEquals(364 * gb, StorageMath.usedBytes(512 * gb, 148 * gb))
    }

    @Test
    fun usedBytes_neverNegativeOrAboveTotal() {
        assertEquals(0L, StorageMath.usedBytes(100, 150))
        assertEquals(100L, StorageMath.usedBytes(100, -5))
        assertEquals(0L, StorageMath.usedBytes(-1, 0))
    }

    @Test
    fun freePercent_isRounded() {
        assertEquals(29, StorageMath.freePercent(512 * gb, 148 * gb))
        assertEquals(33, StorageMath.freePercent(3, 1))
        assertEquals(67, StorageMath.freePercent(3, 2))
    }

    @Test
    fun freePercent_handlesEmptyAndOutOfRange() {
        assertEquals(0, StorageMath.freePercent(0, 0))
        assertEquals(100, StorageMath.freePercent(100, 500))
        assertEquals(0, StorageMath.freePercent(100, -5))
    }

    @Test
    fun categories_withoutApps_putTheRemainderInApps() {
        val result = StorageMath.categories(
            total = 100, free = 20,
            measured = mapOf(IMAGES to 30L, VIDEOS to 20L, AUDIO to 5L),
            appsMeasured = false
        )
        assertEquals(30L, result[IMAGES])
        assertEquals(25L, result[APPS])
        assertEquals(0L, result[OTHER])
        assertEquals(80L, result.values.sum())
    }

    @Test
    fun categories_withApps_putTheRemainderInOther() {
        val result = StorageMath.categories(
            total = 100, free = 20,
            measured = mapOf(IMAGES to 30L, VIDEOS to 20L, APPS to 15L),
            appsMeasured = true
        )
        assertEquals(15L, result[APPS])
        assertEquals(15L, result[OTHER])
        assertEquals(80L, result.values.sum())
    }

    @Test
    fun categories_takeInstallersOutOfTheAppsRemainder() {
        val result = StorageMath.categories(
            total = 100, free = 20,
            measured = mapOf(StorageCategory.INSTALLERS to 10L, IMAGES to 30L),
            appsMeasured = false
        )
        assertEquals(10L, result[StorageCategory.INSTALLERS])
        assertEquals(40L, result[APPS])
        assertEquals(80L, result.values.sum())
    }

    @Test
    fun categories_areInEnumOrderAndComplete() {
        val result = StorageMath.categories(100, 50, emptyMap(), appsMeasured = false)
        assertEquals(StorageCategory.values().toList(), result.keys.toList())
    }

    @Test
    fun categories_overcountedMedia_isScaledToTheUsedSpace() {
        val result = StorageMath.categories(
            total = 100, free = 50,
            measured = mapOf(IMAGES to 60L, VIDEOS to 40L),
            appsMeasured = false
        )
        assertEquals(30L, result[IMAGES])
        assertEquals(20L, result[VIDEOS])
        assertEquals(0L, result[APPS])
    }

    @Test
    fun categories_ignoreNegativeMeasurements() {
        val result = StorageMath.categories(
            100, 50, mapOf(DOCUMENTS to -10L, ARCHIVES to 10L), appsMeasured = false
        )
        assertEquals(0L, result[DOCUMENTS])
        assertEquals(10L, result[ARCHIVES])
        assertEquals(40L, result[APPS])
    }

    @Test
    fun arcs_startAtTheTopAndRunClockwise() {
        val arcs = StorageMath.arcs(listOf(0.25, 0.5), gapDegrees = 0f)
        assertEquals(Arc(-90f, 90f), arcs[0])
        assertEquals(Arc(0f, 180f), arcs[1])
    }

    @Test
    fun arcs_leaveAGapBetweenSegments() {
        val arcs = StorageMath.arcs(listOf(0.5, 0.25), gapDegrees = 4f)
        assertEquals(176f, arcs[0]!!.sweepDegrees, 0.001f)
        assertEquals(86f, arcs[1]!!.sweepDegrees, 0.001f)
        assertEquals(90f, arcs[1]!!.startDegrees, 0.001f)
    }

    @Test
    fun arcs_zeroFractionHasNoArcButKeepsPosition() {
        val arcs = StorageMath.arcs(listOf(0.0, 0.5), gapDegrees = 0f)
        assertNull(arcs[0])
        assertEquals(-90f, arcs[1]!!.startDegrees, 0.001f)
    }

    @Test
    fun arcs_tinySegmentStaysVisible() {
        val arcs = StorageMath.arcs(listOf(0.001), gapDegrees = 4f, minSweepDegrees = 2f)
        assertEquals(2f, arcs[0]!!.sweepDegrees, 0.001f)
    }

    @Test
    fun relativeToLargest_scalesAndClamps() {
        assertEquals(0.5f, StorageMath.relativeToLargest(50, 100), 0.001f)
        assertEquals(1f, StorageMath.relativeToLargest(200, 100), 0.001f)
        assertEquals(0f, StorageMath.relativeToLargest(10, 0), 0.001f)
    }
}
