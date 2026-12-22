/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.PathInterpolator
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

    private val from = RectF()
    private val thumb = RectF()
    private val track = RectF()
    private var progress = 1f
    private var animator: ValueAnimator? = null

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
        animator?.cancel()
        selectedIndex = -1
        progress = 1f
    }

    /** Selecting what is selected already leaves a slide in progress alone. */
    fun select(index: Int) {
        if (index != selectedIndex) {
            val slides = isLaidOut && currentThumb(thumb)
            if (slides) {
                from.set(thumb)
            }
            animator?.cancel()
            selectedIndex = index
            progress = 1f
            if (slides) {
                progress = 0f
                animator = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = SLIDE_DURATION_MS
                    interpolator = PathInterpolator(0.25f, 1f, 0.5f, 1f)
                    addUpdateListener {
                        progress = it.animatedValue as Float
                        this@SlidingSelectionLayout.invalidate()
                    }
                    start()
                }
            }
            invalidate()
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
        val press = if (child.isPressed) PRESS_INSET_DP * density else 0f
        out.set(
            child.left + press, child.top + inset + press, child.right - press,
            child.bottom - inset - press
        )
        if (progress < 1f) {
            out.set(
                from.left + (out.left - from.left) * progress,
                from.top + (out.top - from.top) * progress,
                from.right + (out.right - from.right) * progress,
                from.bottom + (out.bottom - from.bottom) * progress
            )
        }
        return true
    }

    override fun childDrawableStateChanged(child: View) {
        super.childDrawableStateChanged(child)

        invalidate()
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
        const val SLIDE_DURATION_MS = 300L
        const val TRACK_INSET_DP = 6
        const val SEGMENT_INSET_DP = 8
        const val CHIP_INSET_DP = 8
        const val PRESS_INSET_DP = 1.5f
        const val SHADOW_COLOR = 0x1F000000
    }
}
