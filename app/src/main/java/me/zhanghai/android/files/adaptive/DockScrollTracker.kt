/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

/**
 * Turns finger movement into dock actions: a long drag up (content scrolling down) collapses
 * the dock, a long drag down expands it. A change of direction starts counting again.
 */
class DockScrollTracker(private val thresholdPx: Float) {
    enum class Action { NONE, COLLAPSE, EXPAND }

    private var lastY = 0f
    private var accumulated = 0f

    fun onDown(y: Float) {
        lastY = y
        accumulated = 0f
    }

    fun onMove(y: Float): Action {
        val dy = y - lastY
        lastY = y
        if (dy == 0f) {
            return Action.NONE
        }
        if (accumulated != 0f && (dy > 0f) != (accumulated > 0f)) {
            accumulated = 0f
        }
        accumulated += dy
        return when {
            accumulated <= -thresholdPx -> {
                accumulated = 0f
                Action.COLLAPSE
            }
            accumulated >= thresholdPx -> {
                accumulated = 0f
                Action.EXPAND
            }
            else -> Action.NONE
        }
    }
}
