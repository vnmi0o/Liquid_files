/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce

/**
 * A number that glides to its target on a spring, so a retarget in mid-flight stays smooth. The
 * first value is set directly when [startFromZero] is false.
 */
class SpringNumber(
    private val stiffness: Float = 120f,
    private val damping: Float = 1f,
    private val minimumVisibleChange: Float = 1f,
    private val onValue: (Float) -> Unit
) {
    private val holder = FloatValueHolder(0f)
    private val spring = SpringAnimation(holder).apply {
        setSpring(SpringForce().setStiffness(stiffness).setDampingRatio(damping))
        setMinimumVisibleChange(minimumVisibleChange)
        addUpdateListener { _, value, _ -> onValue(value) }
    }
    private var started = false

    fun animateTo(target: Float, startFromZero: Boolean = true) {
        if (!started && !startFromZero) {
            holder.value = target
            onValue(target)
        } else {
            spring.animateToFinalPosition(target)
        }
        started = true
    }

    fun cancel() {
        spring.cancel()
    }
}
