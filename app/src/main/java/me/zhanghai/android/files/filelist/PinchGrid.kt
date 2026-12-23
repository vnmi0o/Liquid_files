/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.util.SparseArray
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import androidx.core.util.size
import androidx.core.view.doOnPreDraw
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.tanh

object PinchGridMath {
    // Past the midpoint, so that fingers resting on it do not flip back and forth.
    private const val STEP = 0.6f
    private const val GIVE = 0.5f
    private const val MAX_GIVE = 0.14f

    /** The columns to show when the fingers ask for [ideal] and [current] are showing. */
    fun step(current: Int, ideal: Float, range: IntRange): Int {
        var columns = current
        while (columns > range.first && ideal < columns - STEP) {
            --columns
        }
        while (columns < range.last && ideal > columns + STEP) {
            ++columns
        }
        return columns
    }

    /** How large cells are drawn between two steps: they follow the fingers, with resistance. */
    fun scale(columns: Int, ideal: Float): Float =
        1f + MAX_GIVE * tanh((columns / ideal - 1f) * GIVE / MAX_GIVE)
}

/**
 * Pinching changes the grid's columns. Between steps the cells grow and shrink around the fingers;
 * at a step the list is laid out once, and every cell glides from where it was to its new place.
 * The cells move, not the list, so touch coordinates stay stable and nothing runs while scrolling.
 */
class PinchGrid(
    private val list: RecyclerView,
    private val layoutManager: GridLayoutManager,
    private val canStart: () -> Boolean,
    private val columnRange: () -> IntRange,
    private val setColumns: (Int) -> Unit
) : RecyclerView.SimpleOnItemTouchListener(), ScaleGestureDetector.OnScaleGestureListener {
    /** Where a cell was, with its width as [scale]; after [glide], how far it is from home. */
    private class Pose(
        val x: Float,
        val y: Float,
        val scale: Float,
        /** Crosses other cells on its way to another row. */
        val crosses: Boolean = false
    )

    private val detector = ScaleGestureDetector(list.context, this).apply {
        // Double tap and drag, and the stylus button, already mean other things in a file list.
        isQuickScaleEnabled = false
        isStylusScaleEnabled = false
    }

    private var isPinching = false
    private var isActive = false
    private var isAwaitingLayout = false
    private var startSpan = 1f
    private var startColumns = 1
    private var focusX = 0f
    private var focusY = 0f
    private var scale = 1f

    private var from = SparseArray<Pose>()
    private var progress = 0f
    private val spring = SpringAnimation(FloatValueHolder()).apply {
        setSpring(SpringForce(0f).setStiffness(420f).setDampingRatio(0.9f))
        setMinimumVisibleChange(0.002f)
        addUpdateListener { _, value, _ ->
            progress = value
            show()
        }
        addEndListener { _, canceled, _, _ ->
            if (!canceled) {
                progress = 0f
                from.clear()
                if (isPinching) show() else finish()
            }
        }
    }

    init {
        list.addOnItemTouchListener(this)
        list.addOnChildAttachStateChangeListener(
            object : RecyclerView.OnChildAttachStateChangeListener {
                override fun onChildViewAttachedToWindow(view: View) {}

                override fun onChildViewDetachedFromWindow(view: View) {
                    if (isActive) {
                        reset(view)
                    }
                }
            }
        )
        list.adapter?.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
            override fun onChanged() = forgetPositions()

            override fun onItemRangeInserted(positionStart: Int, itemCount: Int) =
                forgetPositions()

            override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) = forgetPositions()

            override fun onItemRangeMoved(fromPosition: Int, toPosition: Int, itemCount: Int) =
                forgetPositions()
        })
    }

    override fun onInterceptTouchEvent(rv: RecyclerView, event: MotionEvent): Boolean {
        detector.onTouchEvent(event)
        if (event.pointerCount > 1 && !isPinching && canStart()) {
            // A slow pinch must not select the files that the fingers rest on.
            for (index in 0 until list.childCount) {
                val child = list.getChildAt(index)
                if (child.isPressed) {
                    child.cancelLongPress()
                }
            }
        }
        // From here on the gesture is ours until the last finger lifts.
        return isPinching
    }

    override fun onTouchEvent(rv: RecyclerView, event: MotionEvent) {
        detector.onTouchEvent(event)
    }

    override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
        if (!canStart() || isAwaitingLayout) {
            return false
        }
        list.parent?.requestDisallowInterceptTouchEvent(true)
        list.itemAnimator?.endAnimations()
        // Cells still settling from the last pinch carry on from where they are.
        val wasActive = isActive
        if (wasActive) {
            capture()
        }
        isPinching = true
        isActive = true
        startSpan = detector.currentSpan.coerceAtLeast(1f)
        startColumns = layoutManager.spanCount
        focusX = detector.focusX
        focusY = detector.focusY
        scale = 1f
        if (wasActive) {
            glide()
        }
        return true
    }

    override fun onScale(detector: ScaleGestureDetector): Boolean {
        if (!isPinching || isAwaitingLayout) {
            return true
        }
        if (!canStart()) {
            finish()
            return true
        }
        val ideal = startColumns * startSpan / detector.currentSpan.coerceAtLeast(1f)
        val current = layoutManager.spanCount
        val columns = PinchGridMath.step(current, ideal, columnRange())
        if (columns != current) {
            capture()
            scale = PinchGridMath.scale(columns, ideal)
            keepFocusInPlace(current, columns)
            setColumns(columns)
            list.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            isAwaitingLayout = true
            list.doOnPreDraw {
                isAwaitingLayout = false
                if (isActive) {
                    glide()
                }
            }
        } else {
            scale = PinchGridMath.scale(columns, ideal)
            show()
        }
        return true
    }

    override fun onScaleEnd(detector: ScaleGestureDetector) {
        if (!isPinching) {
            return
        }
        isPinching = false
        if (isAwaitingLayout) {
            // The cells captured for the new layout then glide all the way home.
            scale = 1f
            return
        }
        capture()
        scale = 1f
        glide()
    }

    /** For the keyboard: [delta] more columns, gliding as a pinch does. */
    fun stepBy(delta: Int): Boolean {
        if (!canStart() || isPinching || isAwaitingLayout) {
            return false
        }
        val current = layoutManager.spanCount
        val range = columnRange()
        val columns = (current + delta).coerceIn(range.first, range.last)
        if (columns == current) {
            return true
        }
        list.itemAnimator?.endAnimations()
        capture()
        isActive = true
        focusX = list.width / 2f
        focusY = list.height / 2f
        scale = 1f
        keepFocusInPlace(current, columns)
        setColumns(columns)
        isAwaitingLayout = true
        list.doOnPreDraw {
            isAwaitingLayout = false
            if (isActive) {
                glide()
            }
        }
        return true
    }

    /** Lays the row under the fingers out under them again; a list at its top stays there. */
    private fun keepFocusInPlace(oldColumns: Int, newColumns: Int) {
        if (!list.canScrollVertically(-1)) {
            return
        }
        val child = (0 until list.childCount).map { list.getChildAt(it) }.minByOrNull {
            hypot((it.left + it.right) / 2f - focusX, (it.top + it.bottom) / 2f - focusY)
        } ?: return
        val position = list.getChildAdapterPosition(child)
        if (position == RecyclerView.NO_POSITION) {
            return
        }
        val above = (focusY - child.top) * oldColumns / newColumns
        layoutManager.scrollToPositionWithOffset(
            position, (focusY - above).toInt() - list.paddingTop
        )
    }

    /** Remembers where every cell is drawn now. */
    private fun capture() {
        from.clear()
        for (index in 0 until list.childCount) {
            val child = list.getChildAt(index)
            val position = list.getChildAdapterPosition(child)
            if (position != RecyclerView.NO_POSITION) {
                from.put(
                    position,
                    Pose(
                        centerX(child) + child.translationX, centerY(child) + child.translationY,
                        child.width * child.scaleX
                    )
                )
            }
        }
    }

    /** Starts moving the cells from their captured places to those of the current layout. */
    private fun glide() {
        val captured = from
        from = SparseArray(captured.size)
        for (index in 0 until list.childCount) {
            val child = list.getChildAt(index)
            val position = list.getChildAdapterPosition(child)
            val pose = captured[position] ?: continue
            if (child.width == 0) {
                continue
            }
            val x = pose.x - homeX(child)
            val y = pose.y - homeY(child)
            val crosses = abs(x) > child.width * 1.5f && abs(y) > child.height * 0.5f
            from.put(position, Pose(x, y, pose.scale / child.width - scale, crosses))
        }
        spring.cancel()
        if (from.size == 0) {
            progress = 0f
            if (isPinching) show() else finish()
            return
        }
        progress = 1f
        show()
        spring.setStartValue(1f)
        spring.setStartVelocity(0f)
        spring.animateToFinalPosition(0f)
    }

    private fun show() {
        if (!isActive || isAwaitingLayout) {
            return
        }
        for (index in 0 until list.childCount) {
            val child = list.getChildAt(index)
            val pose = if (progress != 0f) {
                from[list.getChildAdapterPosition(child)]
            } else {
                null
            }
            val offsetX = (pose?.x ?: 0f) * progress
            val offsetY = (pose?.y ?: 0f) * progress
            val childScale = scale + (pose?.scale ?: 0f) * progress
            child.translationX = homeX(child) + offsetX - centerX(child)
            child.translationY = homeY(child) + offsetY - centerY(child)
            child.scaleX = childScale
            child.scaleY = childScale
            // Cells that were not on screen before the step have nowhere to come from.
            child.alpha = when {
                pose == null -> 1f - abs(progress).coerceAtMost(1f)
                // Faint half way, so that its label does not run under the cells it passes.
                pose.crosses -> {
                    val along = progress.coerceIn(0f, 1f)
                    1f - CROSSING_FADE * 4f * along * (1f - along)
                }
                else -> 1f
            }
        }
    }

    private companion object {
        const val CROSSING_FADE = 0.85f
    }

    private fun centerX(child: View): Float = (child.left + child.right) / 2f

    private fun centerY(child: View): Float = (child.top + child.bottom) / 2f

    private fun homeX(child: View): Float = focusX + (centerX(child) - focusX) * scale

    private fun homeY(child: View): Float = focusY + (centerY(child) - focusY) * scale

    private fun forgetPositions() {
        if (!isActive) {
            return
        }
        from.clear()
        if (!isAwaitingLayout) {
            spring.cancel()
            progress = 0f
            if (!isPinching) {
                finish()
            }
        }
    }

    private fun finish() {
        spring.cancel()
        isPinching = false
        isActive = false
        progress = 0f
        scale = 1f
        from.clear()
        for (index in 0 until list.childCount) {
            reset(list.getChildAt(index))
        }
    }

    private fun reset(child: View) {
        child.translationX = 0f
        child.translationY = 0f
        child.scaleX = 1f
        child.scaleY = 1f
        child.alpha = 1f
    }
}
