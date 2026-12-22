/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import kotlin.math.roundToInt

enum class StorageCategory {
    IMAGES,
    VIDEOS,
    AUDIO,
    DOCUMENTS,
    INSTALLERS,
    ARCHIVES,
    APPS,
    OTHER
}

data class Arc(val startDegrees: Float, val sweepDegrees: Float)

object StorageMath {
    private val mediaCategories = listOf(
        StorageCategory.IMAGES, StorageCategory.VIDEOS, StorageCategory.AUDIO,
        StorageCategory.DOCUMENTS, StorageCategory.INSTALLERS, StorageCategory.ARCHIVES
    )

    fun usedBytes(total: Long, free: Long): Long = (total - free).coerceIn(0, total.coerceAtLeast(0))

    fun freePercent(total: Long, free: Long): Int =
        if (total <= 0) 0 else (free.coerceIn(0, total) * 100.0 / total).roundToInt()

    /**
     * Sizes for every category, in enum order, adding up to the used space. [measured] holds what
     * was counted; whatever is left over is Other when apps were measured, otherwise it is shown
     * as Apps (the label there says "Apps & other"). If the counted media exceeds the used space
     * (the same file seen through two volumes), everything is scaled down to fit.
     */
    fun categories(
        total: Long,
        free: Long,
        measured: Map<StorageCategory, Long>,
        appsMeasured: Boolean
    ): Map<StorageCategory, Long> {
        val used = usedBytes(total, free)
        val media = mediaCategories.associateWith { (measured[it] ?: 0L).coerceAtLeast(0) }
        val apps = if (appsMeasured) (measured[StorageCategory.APPS] ?: 0L).coerceAtLeast(0) else 0L
        val known = media.values.sum() + apps
        val result = LinkedHashMap<StorageCategory, Long>()
        if (known > used) {
            val factor = if (known == 0L) 0.0 else used.toDouble() / known
            for (category in StorageCategory.values()) {
                val bytes = if (category in media) media.getValue(category)
                else if (category == StorageCategory.APPS) apps else 0L
                result[category] = (bytes * factor).toLong()
            }
            return result
        }
        val remainder = used - known
        for (category in StorageCategory.values()) {
            result[category] = when (category) {
                in media -> media.getValue(category)
                StorageCategory.APPS -> if (appsMeasured) apps else remainder
                else -> if (appsMeasured) remainder else 0L
            }
        }
        return result
    }

    /**
     * Ring segments clockwise from 12 o'clock for the given fractions of the whole ring. A zero
     * fraction gets no arc; a tiny one is widened to [minSweepDegrees] so it stays visible.
     */
    fun arcs(
        fractions: List<Double>,
        gapDegrees: Float,
        minSweepDegrees: Float = 1.5f
    ): List<Arc?> {
        var start = -90.0
        return fractions.map { fraction ->
            val span = fraction.coerceIn(0.0, 1.0) * 360.0
            val arc = if (span <= 0.0) {
                null
            } else {
                Arc(start.toFloat(), maxOf(span.toFloat() - gapDegrees, minSweepDegrees))
            }
            start += span
            arc
        }
    }

    /** Bar length of [bytes] relative to the biggest category, 0..1. */
    fun relativeToLargest(bytes: Long, largest: Long): Float =
        if (largest <= 0) 0f else (bytes.toFloat() / largest).coerceIn(0f, 1f)
}
