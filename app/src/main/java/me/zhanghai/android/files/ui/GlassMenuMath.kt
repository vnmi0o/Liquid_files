/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/** Pure maths for [GlassMenu], free of Android types so it can be unit tested. */
object GlassMenuMath {
    class Rect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val width: Int
            get() = right - left
        val height: Int
            get() = bottom - top

        override fun equals(other: Any?): Boolean =
            other is Rect && other.left == left && other.top == top && other.right == right &&
                other.bottom == bottom

        override fun hashCode(): Int = ((left * 31 + top) * 31 + right) * 31 + bottom

        override fun toString(): String = "Rect($left, $top, $right, $bottom)"
    }

    class Placement(val rect: Rect, val below: Boolean, val scrolls: Boolean)

    /**
     * Where the menu goes. [bounds] is the usable area, already inset from the screen edges and
     * system bars. The menu opens below the anchor, or above it when there is more room there,
     * lines up with the anchor's nearer side, and is clamped into [bounds]; a menu taller than the
     * room it gets scrolls.
     */
    fun place(anchor: Rect, width: Int, height: Int, bounds: Rect, gap: Int): Placement {
        val menuWidth = width.coerceAtMost(bounds.width).coerceAtLeast(0)
        val anchorCenterX = (anchor.left + anchor.right) / 2
        val boundsCenterX = (bounds.left + bounds.right) / 2
        val preferredLeft = if (anchorCenterX >= boundsCenterX) {
            anchor.right - menuWidth
        } else {
            anchor.left
        }
        val left = preferredLeft.coerceIn(bounds.left, bounds.right - menuWidth)

        val spaceBelow = bounds.bottom - (anchor.bottom + gap).coerceAtLeast(bounds.top)
        val spaceAbove = (anchor.top - gap).coerceAtMost(bounds.bottom) - bounds.top
        val below = spaceBelow >= height || spaceBelow >= spaceAbove
        val space = (if (below) spaceBelow else spaceAbove).coerceAtLeast(0)
        // A short screen (a phone on its side) leaves no useful room on either side of a row in
        // the middle, so the menu covers its button instead of shrinking to a few rows.
        val covers = space < height && space < bounds.height * 3 / 5
        val menuHeight = height.coerceAtMost(if (covers) bounds.height else space)
        val top = if (covers) {
            (if (below) anchor.top else anchor.bottom - menuHeight)
                .coerceIn(bounds.top, bounds.bottom - menuHeight)
        } else if (below) {
            (anchor.bottom + gap).coerceIn(bounds.top, bounds.bottom - menuHeight)
        } else {
            (anchor.top - gap - menuHeight).coerceIn(bounds.top, bounds.bottom - menuHeight)
        }
        return Placement(
            Rect(left, top, left + menuWidth, top + menuHeight), below, menuHeight < height
        )
    }

    /**
     * A damped spring from 0 to 1 over [t] in 0..1: rises fast, overshoots by about 4% and
     * settles at exactly 1 when [t] reaches 1.
     */
    fun spring(t: Float): Float {
        if (t <= 0f) {
            return 0f
        }
        if (t >= 1f) {
            return 1f
        }
        val omega = SPRING_OMEGA
        val zeta = SPRING_DAMPING
        val damped = omega * sqrt(1 - zeta * zeta)
        val decay = exp(-zeta * omega * t)
        return 1 - decay * (cos(damped * t) + zeta * omega / damped * sin(damped * t))
    }

    /** Ease for closing: starts gently, ends fast, like the shape is pulled into the anchor. */
    fun accelerate(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        return c * c
    }

    /** Linear 0..1 progress of [t] across the window [start, end]. */
    fun window(t: Float, start: Float, end: Float): Float =
        ((t - start) / (end - start)).coerceIn(0f, 1f)

    fun lerp(from: Float, to: Float, fraction: Float): Float = from + (to - from) * fraction

    private const val SPRING_OMEGA = 8.5f
    private const val SPRING_DAMPING = 0.7f
}
