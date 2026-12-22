/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Where the dock's liquid blobs are at a collapse progress: 0 is the open pill, 1 is the circle.
 * The pill splits into one blob per tab; the blobs flow to the circle one after another, joined
 * by necks while they are close. Below 0 and above 1 the shape bulges a little, for the overshoot.
 * Expanding plays the same shapes backwards. Pure maths, so it can be unit tested.
 */
object DockMorph {
    /** A stadium: a circle when [halfWidth] equals [radius]. */
    data class Blob(val cx: Float, val cy: Float, val halfWidth: Float, val radius: Float)

    data class Icon(val x: Float, val y: Float, val size: Float, val alpha: Float)

    fun blobs(
        progress: Float,
        left: Float,
        width: Float,
        centerY: Float,
        radius: Float,
        targetX: Float,
        count: Int
    ): List<Blob> {
        val n = max(count, 1)
        if (progress >= 1f) {
            val r = radius * (1f + BULGE * min(progress - 1f, MAX_OVERSHOOT))
            return List(n) { Blob(targetX, centerY, r, r) }
        }
        val over = (-progress).coerceIn(0f, MAX_OVERSHOOT)
        val r0 = radius * (1f + BULGE * over)
        val squeeze = radius * BULGE * over
        val l = left + squeeze
        val w = width - 2 * squeeze
        val p = max(progress, 0f)
        val segment = w / n
        val overlap = radius * OVERLAP
        return List(n) { i ->
            val start = max(l, l + i * segment - overlap)
            val end = min(l + w, l + (i + 1) * segment + overlap)
            val cx0 = (start + end) / 2
            val hw0 = max((end - start) / 2, r0)
            val q = stage(p, i, n)
            val far = if (n > 1) i / (n - 1f) else 0f
            val swell = sin(PI.toFloat() * q)
            val r = r0 * (1f - (SHRINK_NEAR + SHRINK_FAR * far) * swell)
            val halfWidth = r + (hw0 - r0) * (1f - ease((q / BODY_END).coerceAtMost(1f))) +
                radius * STRETCH * far * swell
            Blob(cx0 + (targetX - cx0) * ease(q), centerY, halfWidth, r)
        }
    }

    /**
     * The search drop: waits inside the open pill where it will end up, and is left behind there
     * when the pill flows into the circle at [targetX]. [endX] lies to the right of [targetX].
     */
    fun searchBlob(
        progress: Float,
        endX: Float,
        centerY: Float,
        radius: Float
    ): Blob {
        val over = (progress - 1f).coerceIn(0f, MAX_OVERSHOOT)
        val grown = SEARCH_START + (1f - SEARCH_START) * smoothstep(0.35f, 0.95f, progress)
        val r = radius * grown * (1f + BULGE * over)
        // Drifts off a little when the thread snaps, then comes back.
        return Blob(endX + radius * over, centerY, r, r)
    }

    /** How strong the thread between the circle and the search drop is; gone when at rest. */
    fun searchTether(progress: Float): Float = 1f - smoothstep(TETHER_START, 1f, progress)

    fun searchIconAlpha(progress: Float): Float = smoothstep(0.55f, 0.9f, progress)

    /** How far blob [index] is on its own way, 0 to 1. The blob nearest the circle leaves first. */
    fun stage(progress: Float, index: Int, count: Int): Float {
        if (count <= 1) {
            return progress.coerceIn(0f, 1f)
        }
        val delay = STAGGER * index / (count - 1)
        return ((progress - delay) / (1f - STAGGER)).coerceIn(0f, 1f)
    }

    /**
     * The icon of tab [index] rides from where the bar draws it to the circle's centre. Only the
     * selected one stays; the others fade as their blob leaves.
     */
    fun icon(
        progress: Float,
        index: Int,
        count: Int,
        selected: Int,
        blob: Blob,
        radius: Float,
        startX: Float,
        startY: Float,
        startSize: Float,
        endSize: Float
    ): Icon {
        val q = stage(progress.coerceIn(0f, 1f), index, count)
        val t = ease(q)
        val scale = if (radius > 0f) blob.radius / radius else 1f
        val alpha = if (index == selected) 1f else 1f - smoothstep(ICON_FADE_START, ICON_FADE_END, q)
        return Icon(
            startX + (blob.cx - startX) * t,
            startY + (blob.cy - startY) * t,
            (startSize + (endSize - startSize) * t) * scale,
            alpha
        )
    }

    /**
     * The bridge between the facing ends of two neighbouring blobs, as eight points (p1, h1, h3,
     * p3, p4, h4, h2, p2) in [out]: move to p1, cubic to p3, line to p4, cubic to p2, close.
     * [strength] thins the bridge further. Returns false when the blobs are too far apart or too
     * deep in each other to need one.
     */
    fun neck(a: Blob, b: Blob, out: FloatArray, strength: Float = 1f): Boolean {
        val r1 = a.radius
        val r2 = b.radius
        val x1 = a.cx + a.halfWidth - r1
        val x2 = b.cx - b.halfWidth + r2
        val y1 = a.cy
        val y2 = b.cy
        if (r1 <= 0f || r2 <= 0f || x2 <= x1 || strength <= 0f) {
            return false
        }
        val d = hypot(x2 - x1, y2 - y1)
        val reach = (r1 + r2) * NECK_REACH
        if (d >= reach || d <= abs(r1 - r2)) {
            return false
        }
        // Thins out as the blobs part, so the neck snaps without a jump.
        val v = NECK_SPREAD * strength * (1f - smoothstep(r1 + r2, reach, d))
        val u1: Float
        val u2: Float
        if (d < r1 + r2) {
            u1 = acosClamped((r1 * r1 + d * d - r2 * r2) / (2 * r1 * d))
            u2 = acosClamped((r2 * r2 + d * d - r1 * r1) / (2 * r2 * d))
        } else {
            u1 = 0f
            u2 = 0f
        }
        val pi = PI.toFloat()
        val between = atan2(y2 - y1, x2 - x1)
        val spread = acosClamped((r1 - r2) / d)
        val angle1 = between + u1 + (spread - u1) * v
        val angle2 = between - u1 - (spread - u1) * v
        val angle3 = between + pi - u2 - (pi - u2 - spread) * v
        val angle4 = between - pi + u2 + (pi - u2 - spread) * v
        val p1x = x1 + r1 * cos(angle1)
        val p1y = y1 + r1 * sin(angle1)
        val p2x = x1 + r1 * cos(angle2)
        val p2y = y1 + r1 * sin(angle2)
        val p3x = x2 + r2 * cos(angle3)
        val p3y = y2 + r2 * sin(angle3)
        val p4x = x2 + r2 * cos(angle4)
        val p4y = y2 + r2 * sin(angle4)
        val handleBase = min(v * HANDLE_SIZE, hypot(p3x - p1x, p3y - p1y) / (r1 + r2))
        val handle = handleBase * min(1f, d * 2 / (r1 + r2))
        val h1 = r1 * handle
        val h2 = r2 * handle
        val half = pi / 2
        out[0] = p1x
        out[1] = p1y
        out[2] = p1x + h1 * cos(angle1 - half)
        out[3] = p1y + h1 * sin(angle1 - half)
        out[4] = p3x + h2 * cos(angle3 + half)
        out[5] = p3y + h2 * sin(angle3 + half)
        out[6] = p3x
        out[7] = p3y
        out[8] = p4x
        out[9] = p4y
        out[10] = p4x + h2 * cos(angle4 - half)
        out[11] = p4y + h2 * sin(angle4 - half)
        out[12] = p2x + h1 * cos(angle2 + half)
        out[13] = p2y + h1 * sin(angle2 + half)
        out[14] = p2x
        out[15] = p2y
        return true
    }

    /**
     * Time to progress for one run of [from] to [to]: eases in and out, then overshoots by
     * [overshoot] of the distance and settles back, like a soft spring, by [SETTLED].
     */
    fun travel(from: Float, to: Float, time: Float, overshoot: Float): Float {
        val t = time.coerceIn(0f, 1f)
        val base = ease((t / TRAVEL_END).coerceAtMost(1f))
        val w = ((t - BOUNCE_START) / (SETTLED - BOUNCE_START)).coerceIn(0f, 1f)
        val bounce = sin(PI.toFloat() * w).let { it * it }
        return from + (to - from) * (base + overshoot * bounce)
    }

    fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3 - 2 * t)
    }

    /** Smootherstep: no jump in speed or acceleration at either end. */
    private fun ease(t: Float): Float = t * t * t * (t * (t * 6 - 15) + 10)

    private fun acosClamped(x: Float): Float = acos(x.coerceIn(-1f, 1f))

    private const val STAGGER = 0.3f
    private const val OVERLAP = 1.25f
    private const val BODY_END = 0.45f
    private const val SHRINK_NEAR = 0.12f
    private const val SHRINK_FAR = 0.2f
    private const val STRETCH = 0.45f
    private const val BULGE = 1.2f
    const val MAX_OVERSHOOT = 0.15f
    private const val ICON_FADE_START = 0.05f
    private const val ICON_FADE_END = 0.5f
    private const val SEARCH_START = 0.55f
    private const val TETHER_START = 0.75f
    private const val NECK_REACH = 1.9f
    private const val NECK_SPREAD = 0.5f
    private const val HANDLE_SIZE = 2.4f
    private const val TRAVEL_END = 0.65f
    private const val BOUNCE_START = 0.45f
    /** From here on [travel] is exactly at its end, so the glass can take over without a seam. */
    const val SETTLED = 0.84f
}
