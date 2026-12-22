/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.navigation

import android.animation.TimeAnimator
import android.graphics.Canvas
import android.graphics.Paint
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.AnimationUtils
import androidx.core.graphics.ColorUtils
import androidx.core.view.children
import androidx.recyclerview.widget.RecyclerView
import me.zhanghai.android.files.adaptive.GlassStyle
import me.zhanghai.android.files.adaptive.LensMotion
import me.zhanghai.android.files.adaptive.Spring
import me.zhanghai.android.files.ui.GlassMenuMath
import me.zhanghai.android.files.ui.GlassMenuPress
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * A finger sliding over the sidebar's rows, like over a glass menu: a highlight behind the rows
 * springs from row to row and letting go on a row clicks it. A list that scrolls needs a short
 * hold first, so that a swipe still scrolls it. A long press acts on release, so that holding to
 * start a slide can never remove a favorite by itself.
 */
internal class NavigationSlide(
    private val list: RecyclerView,
    private val topInset: () -> Int,
    private val cancelChildren: () -> Unit
) : RecyclerView.ItemDecoration() {
    private val density = list.resources.displayMetrics.density
    private val slop = ViewConfiguration.get(list.context).scaledTouchSlop
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    /** In the content's coordinates, so that auto-scrolling does not leave the spring behind. */
    private val center = Spring(STIFFNESS, DAMPING)
    private val height = Spring(STIFFNESS, DAMPING)
    private var opacity = 0f
    private var targetOpacity = 0f
    private var highlightLeft = 0f
    private var highlightRight = 0f
    private var scrolled = 0
    private val animator = TimeAnimator().apply {
        setTimeListener { _, _, delta -> onFrame(delta / 1000f) }
    }

    private var pointerId = MotionEvent.INVALID_POINTER_ID
    private var downX = 0f
    private var downY = 0f
    private var x = 0f
    private var y = 0f
    private var pressed = false
    private var sliding = false
    private var consuming = false
    private var moved = false
    private var longPressed = false
    private var selected: View? = null
    private val hold = Runnable { onHold() }
    private val longPress = Runnable { onLongPress() }

    private var canAutoScroll = false
    private var autoScrolling = false
    private var scrollTime = 0L
    private var scrollRest = 0f
    private val autoScroller = Runnable { autoScroll() }

    private val canScroll: Boolean
        get() = list.canScrollVertically(-1) || list.canScrollVertically(1)

    init {
        list.addItemDecoration(this)
        list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                scrolled += dy
            }
        })
    }

    /** Returns true once the gesture is a slide, and the list must not see it any more. */
    fun onTouch(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                release()
                end(false)
                consuming = false
                pointerId = event.getPointerId(0)
                downX = event.x
                downY = event.y
                x = downX
                y = downY
                pressed = list.scrollState == RecyclerView.SCROLL_STATE_IDLE &&
                    !GlassMenuPress.isExploringByTouch(list.context) && y >= topInset() &&
                    list.findChildViewUnder(x, y)?.isClickable == true
                if (pressed) {
                    list.postDelayed(hold, GlassMenuPress.HOLD_MS)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val index = event.findPointerIndex(pointerId)
                if (index >= 0) {
                    x = event.getX(index)
                    y = event.getY(index)
                    if (sliding) {
                        move()
                    } else if (pressed && hypot(x - downX, y - downY) > slop) {
                        // A sideways swipe is left to whoever else wants it.
                        if (!canScroll && abs(y - downY) >= abs(x - downX)) {
                            begin()
                        } else {
                            release()
                        }
                    }
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> release()
            MotionEvent.ACTION_POINTER_UP ->
                if (event.getPointerId(event.actionIndex) == pointerId) {
                    end(true)
                }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                release()
                end(event.actionMasked == MotionEvent.ACTION_UP)
            }
        }
        return consuming
    }

    fun stop() {
        release()
        end(false)
        animator.cancel()
        opacity = 0f
        targetOpacity = 0f
    }

    override fun onDraw(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        if (opacity <= 0f) {
            return
        }
        // Drawn out along its way like a drop, by how fast it goes.
        val stretch = GlassMenuMath.speedStretch(center.velocity, height.value)
        val halfHeight = height.value * (1f + stretch) / 2f
        val halfWidth = (highlightRight - highlightLeft) * (1f - stretch * 0.18f) / 2f
        val middleX = (highlightLeft + highlightRight) / 2f
        val middleY = center.value - scrolled
        val night = GlassStyle.isNight(parent)
        val color = ColorUtils.setAlphaComponent(
            GlassStyle.glyphColor(parent), if (night) 0x2E else 0x1A
        )
        paint.color = ColorUtils.setAlphaComponent(
            color, ((color ushr 24) * opacity).toInt()
        )
        val radius = RADIUS_DP * density
        canvas.drawRoundRect(
            middleX - halfWidth, middleY - halfHeight, middleX + halfWidth, middleY + halfHeight,
            radius, radius, paint
        )
    }

    private fun onHold() {
        if (pressed && list.isAttachedToWindow) {
            begin()
            list.postDelayed(
                longPress, ViewConfiguration.getLongPressTimeout() - GlassMenuPress.HOLD_MS
            )
        }
    }

    private fun onLongPress() {
        if (sliding && !moved && selected?.isLongClickable == true) {
            longPressed = true
            list.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }
    }

    private fun begin() {
        release()
        cancelChildren()
        list.parent?.requestDisallowInterceptTouchEvent(true)
        sliding = true
        consuming = true
        moved = false
        longPressed = false
        canAutoScroll = false
        move()
    }

    private fun release() {
        pressed = false
        list.removeCallbacks(hold)
    }

    private fun move() {
        moved = moved || hypot(x - downX, y - downY) > slop
        if (moved) {
            longPressed = false
            list.removeCallbacks(longPress)
        }
        // The way in from near an edge must not scroll by itself.
        val zone = scrollZone()
        canAutoScroll = canAutoScroll ||
            (y > list.paddingTop + zone && y < list.height - list.paddingBottom - zone)
        select(rowUnderFinger())
        if (!autoScrolling && scrollSpeed() != 0f) {
            autoScrolling = true
            scrollTime = AnimationUtils.currentAnimationTimeMillis()
            scrollRest = 0f
            list.postOnAnimation(autoScroller)
        }
    }

    /** The finger is gone; when [released] on a row, that row is clicked. */
    private fun end(released: Boolean) {
        if (!sliding) {
            return
        }
        val row = if (released) rowUnderFinger() else null
        sliding = false
        autoScrolling = false
        list.removeCallbacks(autoScroller)
        list.removeCallbacks(longPress)
        select(null)
        if (row != null && !(longPressed && row.performLongClick())) {
            row.performClick()
        }
    }

    private fun rowUnderFinger(): View? {
        val tolerance = EDGE_DP * density
        if (x < -tolerance || x > list.width + tolerance || y < topInset()) {
            return null
        }
        val rows = list.children.filter { it.isClickable && it.isEnabled }
            .sortedBy { it.top }.toList()
        val tops = IntArray(rows.size) { rows[it].y.toInt() }
        val bottoms = IntArray(rows.size) { tops[it] + rows[it].height }
        return rows.getOrNull(GlassMenuMath.rowAt(y, tops, bottoms, tolerance))
    }

    private fun select(row: View?) {
        if (row == null) {
            targetOpacity = 0f
        } else {
            val half = row.height / 2f
            val middle = row.y + half
            val target = middle + (y - middle).coerceIn(-half, half) * LEAN + scrolled
            if (selected == null) {
                center.snapTo(target)
                height.snapTo(row.height * APPEAR_SCALE)
            }
            center.target = target
            height.target = row.height.toFloat()
            highlightLeft = row.left.toFloat()
            highlightRight = row.right.toFloat()
            targetOpacity = 1f
            if (row !== selected) {
                list.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
        }
        selected = row
        if (!LensMotion.animationsEnabled()) {
            animator.cancel()
            center.snapTo(center.target)
            height.snapTo(height.target)
            opacity = targetOpacity
        } else if (!animator.isStarted) {
            animator.start()
        }
        list.invalidate()
    }

    private fun onFrame(seconds: Float) {
        center.step(seconds)
        height.step(seconds)
        opacity = if (targetOpacity > opacity) {
            min(opacity + seconds / FADE_IN_SECONDS, targetOpacity)
        } else {
            max(opacity - seconds / FADE_OUT_SECONDS, targetOpacity)
        }
        list.invalidate()
        if (opacity == targetOpacity && center.isSettled(0.5f) && height.isSettled(0.5f)) {
            animator.cancel()
        }
    }

    private fun autoScroll() {
        val speed = scrollSpeed()
        if (speed == 0f) {
            autoScrolling = false
            return
        }
        val now = AnimationUtils.currentAnimationTimeMillis()
        scrollRest += speed * SCROLL_DP * density * (now - scrollTime).coerceIn(0L, 32L) / 1000f
        scrollTime = now
        val step = scrollRest.toInt()
        scrollRest -= step
        if (step != 0) {
            list.scrollBy(0, step)
            select(rowUnderFinger())
        }
        list.postOnAnimation(autoScroller)
    }

    private fun scrollZone(): Float = min(SCROLL_ZONE_DP * density, list.height / 4f)

    private fun scrollSpeed(): Float {
        val tolerance = EDGE_DP * density
        if (!sliding || !moved || !canAutoScroll || x < -tolerance ||
            x > list.width + tolerance) {
            return 0f
        }
        val speed = GlassMenuMath.autoScroll(
            y - list.paddingTop,
            (list.height - list.paddingTop - list.paddingBottom).toFloat(), scrollZone()
        )
        return if (speed != 0f && list.canScrollVertically(if (speed < 0f) -1 else 1)) {
            speed
        } else {
            0f
        }
    }

    private companion object {
        // The glass menu's follow spring and timings.
        const val STIFFNESS = 650f
        const val DAMPING = 0.72f
        const val LEAN = 0.2f
        const val APPEAR_SCALE = 0.85f
        const val FADE_IN_SECONDS = 0.09f
        const val FADE_OUT_SECONDS = 0.16f
        const val RADIUS_DP = 14
        const val EDGE_DP = 8
        const val SCROLL_ZONE_DP = 40

        /** Per second, with the finger at the very edge. */
        const val SCROLL_DP = 480
    }
}
