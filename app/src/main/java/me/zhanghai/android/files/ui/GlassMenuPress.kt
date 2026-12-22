/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import android.annotation.SuppressLint
import android.content.Context
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityManager

/**
 * Opens a button's [GlassMenu] while the finger is still down, after a short hold or when it
 * slides off the button, and passes the rest of the gesture on to the menu. A tap stays a tap, and
 * a list that starts to scroll under the finger still cancels the press.
 */
internal class GlassMenuPress(
    private val button: View,
    private val canOpen: () -> Boolean
) : View.OnTouchListener {
    private val slop = ViewConfiguration.get(button.context).scaledTouchSlop
    private var pointerId = MotionEvent.INVALID_POINTER_ID
    private var startX = 0f
    private var startY = 0f
    private var rawX = 0f
    private var rawY = 0f
    private var pressed = false
    private var opened = false
    private var session: GlassMenu.Session? = null
    private val hold = Runnable { onHold() }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouch(view: View, event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                release()
                opened = false
                session = null
                pointerId = event.getPointerId(0)
                startX = event.rawX
                startY = event.rawY
                rawX = startX
                rawY = startY
                pressed = button.isEnabled && canOpen() && !isExploringByTouch(button.context)
                if (pressed) {
                    button.postDelayed(hold, HOLD_MS)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val index = event.findPointerIndex(pointerId)
                if (index >= 0) {
                    val x = event.getX(index)
                    val y = event.getY(index)
                    // getRawX(int) needs API 29; every pointer is off by the same amount.
                    rawX = event.rawX - event.x + x
                    rawY = event.rawY - event.y + y
                    if (pressed && (x < -slop || y < -slop || x >= button.width + slop ||
                            y >= button.height + slop)) {
                        open()
                    }
                    session?.moveForwarded(rawX, rawY)
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> release()
            MotionEvent.ACTION_POINTER_UP ->
                if (event.getPointerId(event.actionIndex) == pointerId) {
                    endSession(true)
                }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                release()
                endSession(event.actionMasked == MotionEvent.ACTION_UP)
            }
        }
        // Once opened, the button must not see the rest: letting go would click it again.
        return opened
    }

    private fun onHold() {
        if (pressed && button.isAttachedToWindow && button.isShown) {
            open()
        }
    }

    private fun open() {
        release()
        opened = true
        button.parent?.requestDisallowInterceptTouchEvent(true)
        val cancel = MotionEvent.obtain(0, 0, MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
        button.onTouchEvent(cancel)
        cancel.recycle()
        session = GlassMenu.openByPress(button)?.also {
            button.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
            it.beginForwarded(startX, startY, rawX, rawY)
        }
    }

    private fun endSession(released: Boolean) {
        session?.endForwarded(released)
        session = null
    }

    private fun release() {
        pressed = false
        button.removeCallbacks(hold)
    }

    companion object {
        /** Between a tap and a long press, like appcompat's own press-and-drag menus. */
        val HOLD_MS =
            (ViewConfiguration.getTapTimeout() + ViewConfiguration.getLongPressTimeout()) / 2L

        /** Under TalkBack a double-tap-and-hold passes touches through; menus stay click only. */
        fun isExploringByTouch(context: Context): Boolean =
            context.getSystemService(AccessibilityManager::class.java)
                ?.isTouchExplorationEnabled == true
    }
}
