/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.provider.Settings
import android.view.View
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce

/** The screen a tab brings forward fades in and settles from a slightly smaller size. */
object TabMotion {
    private const val STIFFNESS = 600f
    private const val START_SCALE = 0.97f

    private var running: SpringAnimation? = null
    private var target: View? = null

    fun animateIn(view: View?) {
        view ?: return
        running?.cancel()
        target?.let { apply(it, 1f) }
        val scale = Settings.Global.getFloat(
            view.context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f
        )
        if (scale == 0f) {
            running = null
            target = null
            apply(view, 1f)
            return
        }
        target = view
        apply(view, 0f)
        running = SpringAnimation(FloatValueHolder(0f)).apply {
            spring = SpringForce(1f)
                .setStiffness(STIFFNESS)
                .setDampingRatio(SpringForce.DAMPING_RATIO_NO_BOUNCY)
            setMinimumVisibleChange(0.002f)
            addUpdateListener { _, progress, _ -> apply(view, progress) }
            addEndListener { _, canceled, _, _ ->
                if (!canceled) {
                    running = null
                    target = null
                }
            }
            start()
        }
    }

    private fun apply(view: View, progress: Float) {
        view.alpha = progress
        val scale = START_SCALE + (1f - START_SCALE) * progress
        view.scaleX = scale
        view.scaleY = scale
    }
}
