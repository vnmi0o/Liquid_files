/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import androidx.core.view.doOnPreDraw
import androidx.core.view.isInvisible
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce

/**
 * Slides the sidebar in and out with the content attached to its edge. The content is laid out once
 * at its final width and then only translated, so no frame waits for a layout, and a second tap
 * midway turns the motion around from where it is.
 */
class SidebarMotion(private val sidebar: View, private val content: View) {
    private val width: Int
        get() = sidebar.layoutParams.width

    private var visible = true

    private val target: Float
        get() = if (visible) 1f else 0f

    private val fraction = FloatValueHolder(1f)

    private val animation = SpringAnimation(fraction).apply {
        spring = SpringForce(1f)
            .setStiffness(STIFFNESS)
            .setDampingRatio(SpringForce.DAMPING_RATIO_NO_BOUNCY)
        setMinimumVisibleChange(MIN_VISIBLE_CHANGE)
        addUpdateListener { _, value, _ -> place(value) }
        addEndListener { _, canceled, _, _ ->
            if (!canceled) {
                place(target)
            }
        }
    }

    fun setVisible(visible: Boolean, animate: Boolean) {
        this.visible = visible
        val layoutParams = content.layoutParams as ViewGroup.MarginLayoutParams
        layoutParams.marginStart = if (visible) width else 0
        content.layoutParams = layoutParams
        if (!animate || !areAnimationsEnabled()) {
            animation.cancel()
            fraction.value = target
            place(target)
            return
        }
        place(fraction.value)
        // Start the clock after the new layout, or its cost would eat the first frames.
        content.doOnPreDraw { animation.animateToFinalPosition(target) }
    }

    /** [value] is how much of the sidebar shows, from 0 to 1. */
    private fun place(value: Float) {
        val shown = value.coerceIn(0f, 1f)
        val isRtl =
            sidebar.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val direction = if (isRtl) -1 else 1
        val margin = (content.layoutParams as ViewGroup.MarginLayoutParams).marginStart
        sidebar.translationX = -direction * (1 - shown) * width
        content.translationX = direction * (shown * width - margin)
        sidebar.isInvisible = shown == 0f && !visible
    }

    private fun areAnimationsEnabled(): Boolean =
        Settings.Global.getFloat(
            sidebar.context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f
        ) != 0f

    private companion object {
        // Critically damped: within 1% of the end after about 210 ms.
        const val STIFFNESS = 1000f
        const val MIN_VISIBLE_CHANGE = 1f / 400
    }
}
