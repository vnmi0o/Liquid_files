/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import android.animation.ValueAnimator
import android.content.Context
import android.provider.Settings
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator

/**
 * The timing the storage ring and bar share, so that they fill as one. An entrance grows from
 * nothing; an update glides from what is on screen. Both just end when animations are off.
 */
internal class StorageMotion(private val context: Context, onProgress: (Float) -> Unit) {
    // A gentle start and a long, soft landing.
    private val ease = PathInterpolator(0.3f, 0f, 0.1f, 1f)

    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        interpolator = LinearInterpolator()
        addUpdateListener { onProgress(ease.getInterpolation(it.animatedFraction)) }
    }

    val isRunning: Boolean
        get() = animator.isStarted

    /** Returns false, and does nothing else, when the change should be shown at once. */
    fun start(isEntrance: Boolean): Boolean {
        animator.cancel()
        val scale = Settings.Global.getFloat(
            context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f
        )
        if (scale == 0f) {
            return false
        }
        animator.duration = if (isEntrance) ENTRANCE_MILLIS else UPDATE_MILLIS
        // Lets the screen's own fade get going first.
        animator.startDelay = if (isEntrance) ENTRANCE_DELAY_MILLIS else 0
        animator.start()
        return true
    }

    fun cancel() {
        animator.cancel()
    }

    private companion object {
        const val ENTRANCE_MILLIS = 1000L
        const val ENTRANCE_DELAY_MILLIS = 100L
        const val UPDATE_MILLIS = 600L
    }
}
