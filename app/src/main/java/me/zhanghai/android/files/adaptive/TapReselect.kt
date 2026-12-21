/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import kotlin.math.abs

/** Detects a plain tap on the tab that is already selected (the tab bar does not report those). */
class TapReselect(private val slop: Float) {
    private var downX = 0f
    private var downY = 0f
    private var armed = false

    /** [index] is the tab under the finger, or -1 when the finger is not on the bar. */
    fun onDown(x: Float, y: Float, index: Int, selected: Int) {
        downX = x
        downY = y
        armed = index >= 0 && index == selected
    }

    fun onMove(x: Float, y: Float) {
        if (abs(x - downX) > slop || abs(y - downY) > slop) {
            armed = false
        }
    }

    fun onCancel() {
        armed = false
    }

    /** True when the finger went down and up on the selected tab without wandering. */
    fun onUp(x: Float, y: Float): Boolean {
        onMove(x, y)
        val result = armed
        armed = false
        return result
    }
}
