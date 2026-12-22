/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import android.os.SystemClock
import android.view.View
import android.view.animation.PathInterpolator
import me.zhanghai.android.files.R

/**
 * A folder's contents arrive as one piece: the whole list (rows and the dividers drawn between
 * them) fades in while sliding a short way, from the end side when going deeper and from the start
 * side when going back. Only alpha and translationX are animated; translationY belongs to the
 * overscroll bounce. Durations follow the system animator scale.
 */
object ListEnterMotion {
    const val FADE = 0
    const val FORWARD = 1
    const val BACK = -1
    /** The contents are just there, because something else already brought them in. */
    const val NONE = 2

    private const val SLIDE_DURATION_MS = 300L
    private const val FADE_DURATION_MS = 200L
    private const val OFFSET_DP = 32f
    // A pending direction older than this belongs to a load that never showed rows.
    private const val PENDING_TIMEOUT_MS = 4000L

    private val interpolator = PathInterpolator(0.2f, 0f, 0f, 1f)

    private class Pending(val direction: Int, val time: Long)

    /** Remembers how the next contents of [list] should come in. */
    fun setPending(list: View, direction: Int) {
        list.setTag(R.id.lf_list_enter_motion, Pending(direction, SystemClock.uptimeMillis()))
    }

    /**
     * Plays the motion remembered for [list], or a plain fade when there is none. A new list's
     * first contents skip the plain fade, so that opening the app shows them at once.
     */
    fun startPending(list: View, isFirstContents: Boolean) {
        val pending = list.getTag(R.id.lf_list_enter_motion) as? Pending
        list.setTag(R.id.lf_list_enter_motion, null)
        val direction = if (
            pending != null && SystemClock.uptimeMillis() - pending.time < PENDING_TIMEOUT_MS
        ) {
            pending.direction
        } else {
            FADE
        }
        if (direction == NONE) {
            finish(list)
            return
        }
        if (isFirstContents && direction == FADE) {
            return
        }
        play(list, direction)
    }

    fun play(view: View, direction: Int) {
        view.animate().cancel()
        val rtl = view.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val offset = OFFSET_DP * view.resources.displayMetrics.density * direction *
            (if (rtl) -1 else 1)
        view.alpha = 0f
        view.translationX = offset
        view.animate()
            .alpha(1f)
            .translationX(0f)
            .setDuration(if (direction == FADE) FADE_DURATION_MS else SLIDE_DURATION_MS)
            .setInterpolator(interpolator)
            .start()
    }

    /** Jumps to the end, for a view that goes away mid-motion. */
    fun finish(view: View) {
        view.animate().cancel()
        view.alpha = 1f
        view.translationX = 0f
    }
}
