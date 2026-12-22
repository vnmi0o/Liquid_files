/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.preview

import kotlin.math.ceil
import kotlin.math.floor

/**
 * One axis of a list that is drawn [zoom] times as large. The pan is where the list's start edge
 * is drawn, in screen pixels: 0 at the start, negative further on.
 */
internal object ZoomMath {
    fun minPan(size: Int, zoom: Float): Float = (size - size * zoom).coerceAtMost(0f)

    fun clampPan(pan: Float, size: Int, zoom: Float): Float = pan.coerceIn(minPan(size, zoom), 0f)

    /** The pan that keeps the point under [focus] there while the zoom changes. */
    fun panForZoom(pan: Float, focus: Float, zoom: Float, newZoom: Float): Float =
        focus - (focus - pan) / zoom * newZoom

    /** How far the list itself has to scroll, in its own pixels, for what panning cannot reach. */
    fun scrollFor(pan: Float, size: Int, zoom: Float): Int {
        val min = minPan(size, zoom)
        return when {
            pan > 0f -> -ceil(pan / zoom).toInt()
            pan < min -> ceil((min - pan) / zoom).toInt()
            else -> 0
        }
    }

    /**
     * What is on screen of a child from [start] to [end] in the list, relative to the child; null
     * when that is nothing.
     */
    fun visiblePart(start: Float, end: Float, pan: Float, size: Int, zoom: Float): IntRange? {
        val from = maxOf(start, -pan / zoom) - start
        val to = minOf(end, (size - pan) / zoom) - start
        return if (to - from < 1f) null else floor(from).toInt()..ceil(to).toInt()
    }
}
