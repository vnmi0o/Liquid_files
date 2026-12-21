/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.view.View
import android.view.animation.PathInterpolator

/** The screen a tab brings forward fades in and settles from a slightly smaller size. */
object TabMotion {
    private const val DURATION_MS = 220L
    private const val START_SCALE = 0.97f

    fun animateIn(view: View?) {
        view ?: return
        view.animate().cancel()
        view.alpha = 0f
        view.scaleX = START_SCALE
        view.scaleY = START_SCALE
        view.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(DURATION_MS)
            .setInterpolator(PathInterpolator(0.22f, 1f, 0.36f, 1f))
            .start()
    }
}
