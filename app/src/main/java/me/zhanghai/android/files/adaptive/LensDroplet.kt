/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** A damped spring that keeps its speed when its target or its stiffness changes mid-flight. */
class Spring(var stiffness: Float, var dampingRatio: Float) {
    var value = 0f
        private set
    var velocity = 0f
        private set
    var target = 0f

    fun step(seconds: Float) {
        var left = min(seconds, MAX_FRAME)
        val damping = 2f * dampingRatio * sqrt(stiffness)
        while (left > 0f) {
            val dt = min(left, SUB_STEP)
            velocity += (stiffness * (target - value) - damping * velocity) * dt
            value += velocity * dt
            left -= dt
        }
    }

    fun isSettled(distance: Float): Boolean =
        abs(target - value) < distance && abs(velocity) < distance * SETTLED_SPEED

    fun snapTo(value: Float) {
        this.value = value
        target = value
        velocity = 0f
    }

    /** Moves the origin of what is measured, which leaves the target and the speed alone. */
    fun shift(delta: Float) {
        value += delta
    }

    private companion object {
        /** After a dropped frame the spring slows down rather than jumps. */
        const val MAX_FRAME = 0.034f
        const val SUB_STEP = 0.002f
        const val SETTLED_SPEED = 15f
    }
}

/**
 * The shape of the dock's lens while it moves: a droplet that swells under a finger, stretches
 * along its way in proportion to its speed, wobbles once when it stops, and flattens against the
 * ends of the bar instead of leaving it. Lengths in pixels. Pure maths, so it can be unit tested.
 */
class LensDroplet {
    /** Left edge of the unscaled lens. */
    private val position = Spring(SLIDE_STIFFNESS, SLIDE_DAMPING)
    private val press = Spring(300f, 0.5f)
    private val stretch = Spring(420f, 0.5f)

    var scaleX = 1f
        private set
    var scaleY = 1f
        private set
    /** Left edge of the lens before scaling about its centre, kept inside the bar. */
    var x = 0f
        private set

    fun setPressed(pressed: Boolean) {
        press.target = if (pressed) 1f else 0f
    }

    /** Glides to [target] with a slight overshoot. */
    fun slideTo(target: Float) {
        position.stiffness = SLIDE_STIFFNESS
        position.dampingRatio = SLIDE_DAMPING
        position.target = target
    }

    /** Stays close to a finger that wants the lens at [target]. */
    fun follow(target: Float) {
        position.stiffness = FOLLOW_STIFFNESS
        position.dampingRatio = FOLLOW_DAMPING
        position.target = target
    }

    fun snapTo(target: Float) {
        position.snapTo(target)
        press.snapTo(0f)
        stretch.snapTo(0f)
        x = target
        scaleX = 1f
        scaleY = 1f
    }

    /** Returns false once the lens is at rest, exactly on its target and unscaled if released. */
    fun step(seconds: Float, width: Float, left: Float, right: Float, maxScaleY: Float): Boolean {
        if (width <= 0f) {
            return false
        }
        position.step(seconds)
        val speed = abs(position.velocity) / width
        stretch.target = MAX_STRETCH * speed / (speed + HALF_STRETCH_SPEED)
        press.step(seconds)
        stretch.step(seconds)
        val moving = !position.isSettled(0.5f) || !press.isSettled(0.002f) ||
            abs(stretch.value) > 0.002f || abs(stretch.velocity) > 0.03f
        if (!moving) {
            position.snapTo(position.target)
            press.snapTo(press.target)
            stretch.snapTo(0f)
        }
        shape(width, left, right, maxScaleY)
        return moving
    }

    private fun shape(width: Float, left: Float, right: Float, maxScaleY: Float) {
        val beyond = max(max(left - position.value, position.value + width - right), 0f)
        val squash = min(beyond / width * SQUASH, MAX_SQUASH)
        val swell = 1f + PRESS_SWELL * press.value
        scaleX = swell * (1f + stretch.value) * (1f - squash)
        scaleY = min(swell * (1f - stretch.value * 0.5f) * (1f + squash * 0.5f), maxScaleY)
        // The library's lens samples nothing outside the bar and would turn black there.
        val half = width * scaleX / 2f
        val center = position.value + width / 2f
        val inside = if (right - left > 2f * half) {
            center.coerceIn(left + half, right - half)
        } else {
            (left + right) / 2f
        }
        x = inside - width / 2f
    }

    private companion object {
        const val SLIDE_STIFFNESS = 380f
        const val SLIDE_DAMPING = 0.72f
        const val FOLLOW_STIFFNESS = 2600f
        const val FOLLOW_DAMPING = 0.9f
        const val PRESS_SWELL = 0.1f
        const val MAX_STRETCH = 0.26f
        /** In lens widths per second. */
        const val HALF_STRETCH_SPEED = 14f
        const val SQUASH = 0.5f
        const val MAX_SQUASH = 0.14f
    }
}
