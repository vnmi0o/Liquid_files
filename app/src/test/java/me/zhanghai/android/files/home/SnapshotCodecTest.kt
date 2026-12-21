/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SnapshotCodecTest {
    private val snapshot = StorageSnapshot(
        totalBytes = 512, freeBytes = 148, scannedAtMillis = 1_700_000_000_000L,
        categoryBytes = StorageCategory.values().withIndex().associate { (i, c) -> c to (i + 1) * 10L }
    )

    @Test
    fun roundTrip_keepsEverything() {
        assertEquals(snapshot, SnapshotCodec.decode(SnapshotCodec.encode(snapshot)))
    }

    @Test
    fun categoryOrder_isPreserved() {
        val decoded = SnapshotCodec.decode(SnapshotCodec.encode(snapshot))!!
        assertEquals(StorageCategory.values().toList(), decoded.categoryBytes.keys.toList())
        assertEquals(10L, decoded.categoryBytes[StorageCategory.IMAGES])
        assertEquals(70L, decoded.categoryBytes[StorageCategory.OTHER])
    }

    @Test
    fun missingCategory_isWrittenAsZero() {
        val sparse = snapshot.copy(categoryBytes = mapOf(StorageCategory.AUDIO to 5L))
        val decoded = SnapshotCodec.decode(SnapshotCodec.encode(sparse))!!
        assertEquals(5L, decoded.categoryBytes[StorageCategory.AUDIO])
        assertEquals(0L, decoded.categoryBytes[StorageCategory.IMAGES])
    }

    @Test
    fun garbage_decodesToNull() {
        assertNull(SnapshotCodec.decode(null))
        assertNull(SnapshotCodec.decode(""))
        assertNull(SnapshotCodec.decode("v1;1;2;3"))
        assertNull(SnapshotCodec.decode("v1;a;2;3;1,2,3,4,5,6,7"))
        assertNull(SnapshotCodec.decode("v1;1;2;3;1,2,3"))
    }

    @Test
    fun otherVersion_decodesToNull() {
        val text = SnapshotCodec.encode(snapshot).replaceFirst("v1", "v9")
        assertNull(SnapshotCodec.decode(text))
    }

    @Test
    fun derivedValues_followTheTotals() {
        assertEquals(364L, snapshot.usedBytes)
        assertEquals(29, snapshot.freePercent)
    }
}
