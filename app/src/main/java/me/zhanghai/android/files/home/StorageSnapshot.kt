/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

data class StorageSnapshot(
    val totalBytes: Long,
    val freeBytes: Long,
    val categoryBytes: Map<StorageCategory, Long>,
    val scannedAtMillis: Long
) {
    val usedBytes: Long get() = StorageMath.usedBytes(totalBytes, freeBytes)

    val freePercent: Int get() = StorageMath.freePercent(totalBytes, freeBytes)
}

object SnapshotCodec {
    private const val VERSION = "v1"

    fun encode(snapshot: StorageSnapshot): String =
        listOf(
            VERSION, snapshot.totalBytes, snapshot.freeBytes, snapshot.scannedAtMillis,
            StorageCategory.values().joinToString(",") { (snapshot.categoryBytes[it] ?: 0L).toString() }
        ).joinToString(";")

    fun decode(text: String?): StorageSnapshot? {
        val parts = text?.split(';') ?: return null
        if (parts.size != 5 || parts[0] != VERSION) {
            return null
        }
        val total = parts[1].toLongOrNull() ?: return null
        val free = parts[2].toLongOrNull() ?: return null
        val time = parts[3].toLongOrNull() ?: return null
        val sizes = parts[4].split(',').map { it.toLongOrNull() ?: return null }
        val categories = StorageCategory.values()
        if (sizes.size != categories.size) {
            return null
        }
        return StorageSnapshot(total, free, categories.zip(sizes).toMap(LinkedHashMap()), time)
    }
}
