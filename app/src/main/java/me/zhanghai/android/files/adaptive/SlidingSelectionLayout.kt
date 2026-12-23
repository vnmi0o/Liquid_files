/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.animation.TimeAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.ColorInt
import androidx.core.view.children
import com.google.android.material.color.MaterialColors
import kotlin.math.abs

/**
 * A row of text choices with one highlight that slides to the chosen one. With a track it is an
 * iOS-like segmented control, whose highlight can also be dragged along.
 */
class SlidingSelectionLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {
    /** Called when the user picks another choice; the highlight has already set off. */
    var onSelect: ((Int) -> Unit)? = null

    var maxWidth = 0

    private var selectedIndex = -1

    private val density = resources.displayMetrics.density
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var trackPaint: Paint? = null

    private val thumb = RectF()
    private val track = RectF()
    // How far the highlight's sides still are from the chosen child's, and how much it gives way.
    private val leftOffset = Spring(SLIDE_STIFFNESS, SLIDE_DAMPING)
    private val rightOffset = Spring(SLIDE_STIFFNESS, SLIDE_DAMPING)
    private val press = Spring(PRESS_STIFFNESS, PRESS_DAMPING)
    private val animator = TimeAnimator().apply {
        setTimeListener { animation, _, delta ->
            val seconds = delta / 1000f
            leftOffset.step(seconds)
            rightOffset.step(seconds)
            press.step(seconds)
            if (leftOffset.isSettled(0.5f) && rightOffset.isSettled(0.5f) &&
                press.isSettled(0.01f)) {
                settle()
                animation.cancel()
            }
            invalidate()
        }
    }

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var isDragging = false

    fun setColors(@ColorInt thumbColor: Int, @ColorInt trackColor: Int? = null) {
        thumbPaint.color = thumbColor
        trackPaint = trackColor?.let { color ->
            thumbPaint.setShadowLayer(3 * density, 0f, density, SHADOW_COLOR)
            Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        }
        invalidate()
    }

    /** Call after the choices have been added. */
    fun listenToChoices() {
        children.forEachIndexed { index, child -> child.setOnClickListener { choose(index) } }
    }

    /** Forgets the highlight, for a new set of choices. */
    fun reset() {
        animator.cancel()
        settle()
        selectedIndex = -1
    }

    private fun settle() {
        leftOffset.snapTo(0f)
        rightOffset.snapTo(0f)
        press.snapTo(press.target)
    }

    private fun startSprings() {
        if (LensMotion.animationsEnabled() && isAttachedToWindow) {
            if (!animator.isStarted) {
                animator.start()
            }
        } else {
            settle()
        }
        invalidate()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        settle()
        super.onDetachedFromWindow()
    }

    /** Selecting what is selected already leaves a slide in progress alone. */
    fun select(index: Int) {
        if (index != selectedIndex) {
            val old = getChildAt(selectedIndex)
            val new = getChildAt(index)
            selectedIndex = index
            press.target = if (new?.isPressed == true) 1f else 0f
            if (isLaidOut && old != null && old.width > 0 && new != null && new.width > 0) {
                leftOffset.shift((old.left - new.left).toFloat())
                rightOffset.shift((old.right - new.right).toFloat())
                startSprings()
            } else {
                settle()
                invalidate()
            }
        }
        children.forEachIndexed { childIndex, child ->
            child.isSelected = childIndex == index
            (child as TextView).setTextColor(
                MaterialColors.getColor(
                    child,
                    if (childIndex == index) {
                        com.google.android.material.R.attr.colorOnSurface
                    } else {
                        android.R.attr.textColorSecondary
                    }
                )
            )
        }
    }

    private fun choose(index: Int) {
        if (index == selectedIndex) {
            return
        }
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        select(index)
        onSelect?.invoke(index)
    }

    /** Where the highlight is right now, which follows the chosen child through layout changes. */
    private fun currentThumb(out: RectF): Boolean {
        val child = getChildAt(selectedIndex) ?: return false
        if (child.width == 0) {
            return false
        }
        val inset = (if (trackPaint != null) SEGMENT_INSET_DP else CHIP_INSET_DP) * density
        // Gives way a little under the finger.
        val press = press.value * PRESS_INSET_DP * density
        out.set(
            child.left + leftOffset.value + press, child.top + inset + press,
            child.right + rightOffset.value - press, child.bottom - inset - press
        )
        return true
    }

    override fun childDrawableStateChanged(child: View) {
        super.childDrawableStateChanged(child)

        val target = if (getChildAt(selectedIndex)?.isPressed == true) 1f else 0f
        if (press.target != target) {
            press.target = target
            startSprings()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        var widthSpec = widthMeasureSpec
        if (maxWidth > 0 && MeasureSpec.getSize(widthSpec) > maxWidth) {
            widthSpec = MeasureSpec.makeMeasureSpec(maxWidth, MeasureSpec.getMode(widthSpec))
        }
        super.onMeasure(widthSpec, heightMeasureSpec)
    }

    override fun dispatchDraw(canvas: Canvas) {
        trackPaint?.let {
            val inset = TRACK_INSET_DP * density
            track.set(0f, inset, width.toFloat(), height - inset)
            canvas.drawRoundRect(track, track.height() / 2, track.height() / 2, it)
        }
        if (currentThumb(thumb)) {
            canvas.drawRoundRect(thumb, thumb.height() / 2, thumb.height() / 2, thumbPaint)
        }
        super.dispatchDraw(canvas)
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        if (trackPaint == null) {
            return false
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                isDragging = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = abs(event.x - downX)
                if (!isDragging && dx > touchSlop && dx > abs(event.y - downY)) {
                    isDragging = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
            }
        }
        return isDragging
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (trackPaint == null) {
            return super.onTouchEvent(event)
        }
        if (isDragging && (event.actionMasked == MotionEvent.ACTION_MOVE ||
                event.actionMasked == MotionEvent.ACTION_UP)) {
            val index = children.indexOfFirst { event.x >= it.left && event.x < it.right }
            if (index >= 0) {
                choose(index)
            }
        }
        return true
    }

    private companion object {
        const val SLIDE_STIFFNESS = 420f
        const val SLIDE_DAMPING = 0.86f
        const val PRESS_STIFFNESS = 700f
        const val PRESS_DAMPING = 0.8f
        const val TRACK_INSET_DP = 6
        const val SEGMENT_INSET_DP = 8
        const val CHIP_INSET_DP = 8
        const val PRESS_INSET_DP = 1.5f
        const val SHADOW_COLOR = 0x1F000000
    }
}
