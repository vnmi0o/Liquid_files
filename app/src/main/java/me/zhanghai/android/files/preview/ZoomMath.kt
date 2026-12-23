/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.preview

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

/**
 * One axis of a list that is drawn [zoom] times as large. The pan is where the list's start edge
 * is drawn, in screen pixels: 0 at the start, negative further on. At a zoom of 1 a page fits on
 * screen; below that the list is only drawn smaller, in the middle.
 */
internal object ZoomMath {
    /** How far a pinch may make a page smaller than fitting, before it springs back. */
    const val MIN_ZOOM = 0.8f

    private const val MAX_ZOOM = 5f
    private const val DOUBLE_TAP_ZOOM = 2.5f

    /** [fitWidth] is the zoom at which a page fitted to the screen's height fills its width. */
    fun maxZoom(fitWidth: Float): Float = max(MAX_ZOOM, 2 * fitWidth)

    fun doubleTapZoom(fitWidth: Float): Float = max(DOUBLE_TAP_ZOOM, fitWidth)

    fun coerceZoom(zoom: Float, fitWidth: Float): Float =
        zoom.coerceIn(MIN_ZOOM, maxZoom(fitWidth))

    /**
     * The pan across, where the pages are [inset] from both sides of the list. A page narrower
     * than the screen stays in the middle; a wider one cannot be moved further from either side
     * than [margin].
     */
    fun panAcross(pan: Float, size: Int, zoom: Float, inset: Float, margin: Float): Float {
        val kept = margin.coerceAtMost(inset)
        return if (zoom < 1f || (size - 2 * inset) * zoom <= size - 2 * kept) {
            size * (1 - zoom) / 2
        } else {
            val end = kept - inset * zoom
            // Where the page only just fills the screen, rounding can put the two out of order.
            val start = (size - kept - (size - inset) * zoom).coerceAtMost(end)
            pan.coerceIn(start, end)
        }
    }

    /**
     * How far to scroll, once a zoom is back at fit, for the page from [top] to [bottom] to be
     * whole between [start] and [end]; 0 when it is, or when it is too long for that.
     */
    fun scrollToShow(top: Int, bottom: Int, start: Int, end: Int): Int =
        when {
            bottom - top > end - start -> 0
            top < start -> top - start
            bottom > end -> bottom - end
            else -> 0
        }

    fun panDown(pan: Float, size: Int, zoom: Float): Float =
        if (zoom < 1f) size * (1 - zoom) / 2 else clampPan(pan, size, zoom)

    fun minPan(size: Int, zoom: Float): Float = (size - size * zoom).coerceAtMost(0f)

    fun clampPan(pan: Float, size: Int, zoom: Float): Float = pan.coerceIn(minPan(size, zoom), 0f)

    /** The pan that keeps the point under [focus] there while the zoom changes. */
    fun panForZoom(pan: Float, focus: Float, zoom: Float, newZoom: Float): Float =
        focus - (focus - pan) / zoom * newZoom

    /** How far the list itself has to scroll, in its own pixels, for what panning cannot reach. */
    fun scrollFor(pan: Float, size: Int, zoom: Float): Int {
        val min = minPan(size, zoom)
        return when {
            zoom < 1f -> 0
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
