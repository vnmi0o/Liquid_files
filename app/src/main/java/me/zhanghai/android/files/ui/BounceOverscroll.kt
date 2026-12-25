/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import android.content.Context
import android.graphics.Canvas
import android.provider.Settings
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.EdgeEffect
import android.widget.ScrollView
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.abs

/** The resistance of a rubber band: [raw] is the finger's travel past an edge, in pixels. */
object RubberBand {
    private const val COEFFICIENT = 0.55f

    /** How far the content moves; always less than [dimension]. */
    fun offset(raw: Float, dimension: Float): Float =
        if (raw <= 0f || dimension <= 0f) {
            0f
        } else {
            (1f - 1f / (raw * COEFFICIENT / dimension + 1f)) * dimension
        }

    /** The finger travel that gives [offset], for catching a bounce midway. */
    fun raw(offset: Float, dimension: Float): Float {
        if (offset <= 0f || dimension <= 0f) {
            return 0f
        }
        val clamped = offset.coerceAtMost(dimension * 0.95f)
        return clamped * dimension / (COEFFICIENT * (dimension - clamped))
    }
}

/**
 * iOS-like bounce at the top and bottom edges, also when the content does not fill the screen.
 * The scroller's children move rather than the scroller itself, so touch coordinates stay stable.
 * [BounceScrollView] does the same for a ScrollView.
 */
object BounceOverscroll {
    /**
     * @param top false leaves the top edge alone, for pull-to-refresh.
     * @param followers views outside the list that move with it, such as the empty-state text.
     */
    fun attach(list: RecyclerView, top: Boolean = true, followers: List<View> = emptyList()) {
        var translation = 0f
        lateinit var topEdge: BounceEdge
        lateinit var bottomEdge: BounceEdge
        val apply = {
            translation = topEdge.offset - bottomEdge.offset
            for (index in 0 until list.childCount) {
                list.getChildAt(index).translationY = translation
            }
            followers.forEach { it.translationY = translation }
            // Item decorations follow the rows.
            list.invalidate()
        }
        topEdge = BounceEdge(list, apply)
        bottomEdge = BounceEdge(list, apply)
        list.overScrollMode = View.OVER_SCROLL_ALWAYS
        list.addOnChildAttachStateChangeListener(
            object : RecyclerView.OnChildAttachStateChangeListener {
                override fun onChildViewAttachedToWindow(view: View) {
                    if (translation != 0f) {
                        view.translationY = translation
                    }
                }

                override fun onChildViewDetachedFromWindow(view: View) {
                    if (translation != 0f) {
                        view.translationY = 0f
                    }
                }
            }
        )
        list.edgeEffectFactory = object : RecyclerView.EdgeEffectFactory() {
            override fun createEdgeEffect(view: RecyclerView, direction: Int): EdgeEffect =
                when (direction) {
                    RecyclerView.EdgeEffectFactory.DIRECTION_TOP ->
                        BounceEdgeEffect(view.context, if (top) topEdge else null, view)
                    RecyclerView.EdgeEffectFactory.DIRECTION_BOTTOM ->
                        BounceEdgeEffect(view.context, bottomEdge, view)
                    else -> super.createEdgeEffect(view, direction)
                }
        }
    }

    /** Replaces the platform stretch; with no [edge] it only suppresses it. */
    private class BounceEdgeEffect(
        context: Context,
        private val edge: BounceEdge?,
        private val view: View
    ) : EdgeEffect(context) {
        private val height: Float
            get() = view.height.coerceAtLeast(1).toFloat()

        override fun onPull(deltaDistance: Float) {
            edge?.pull(deltaDistance * height)
        }

        override fun onPull(deltaDistance: Float, displacement: Float) {
            onPull(deltaDistance)
        }

        override fun onPullDistance(deltaDistance: Float, displacement: Float): Float {
            val edge = edge ?: return 0f
            val before = edge.raw
            edge.pull(deltaDistance * height)
            return (edge.raw - before) / height
        }

        override fun getDistance(): Float = (edge?.raw ?: 0f) / height

        override fun onRelease() {
            edge?.release()
        }

        override fun onAbsorb(velocity: Int) {
            edge?.bounce(velocity.toFloat())
        }

        override fun isFinished(): Boolean = (edge?.raw ?: 0f) == 0f

        override fun finish() {
            edge?.reset()
        }

        override fun draw(canvas: Canvas): Boolean = false
    }
}

/** One edge's displacement: [offset] is what is shown, [raw] the finger travel behind it. */
internal class BounceEdge(private val view: View, private val onChange: () -> Unit) {
    var offset = 0f
        private set
    var raw = 0f
        private set

    private var animation: SpringAnimation? = null

    private val dimension: Float
        get() = view.height.toFloat()

    fun pull(delta: Float) {
        stop()
        raw = (raw + delta).coerceAtLeast(0f)
        offset = RubberBand.offset(raw, dimension)
        onChange()
    }

    /** Springs back from wherever it is, unless it is already doing so. */
    fun release() {
        if (animation == null && raw > 0f) {
            bounce(0f)
        }
    }

    /** Springs back, starting with [velocity] pixels per second away from the edge. */
    fun bounce(velocity: Float) {
        stop()
        val scale = Settings.Global.getFloat(
            view.context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f
        )
        if (scale == 0f) {
            reset()
            return
        }
        animation = SpringAnimation(FloatValueHolder(offset)).apply {
            spring = SpringForce(0f)
                .setStiffness(STIFFNESS)
                .setDampingRatio(SpringForce.DAMPING_RATIO_NO_BOUNCY)
            setStartValue(offset)
            setStartVelocity(velocity.coerceIn(-MAX_VELOCITY, MAX_VELOCITY))
            setMinValue(0f)
            setMinimumVisibleChange(0.5f)
            addUpdateListener { _, value, _ -> show(value) }
            addEndListener { _, canceled, _, _ ->
                if (!canceled) {
                    animation = null
                    show(0f)
                }
            }
            start()
        }
    }

    fun stop() {
        animation?.cancel()
        animation = null
    }

    fun reset() {
        stop()
        show(0f)
    }

    private fun show(value: Float) {
        offset = value
        raw = RubberBand.raw(value, dimension)
        onChange()
    }

    private companion object {
        const val STIFFNESS = 220f
        const val MAX_VELOCITY = 8000f
    }
}

/** A ScrollView that bounces at both edges, whether or not its content fills it. */
class BounceScrollView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : ScrollView(context, attrs) {
    private val topEdge: BounceEdge = BounceEdge(this) { applyOffset() }
    private val bottomEdge: BounceEdge = BounceEdge(this) { applyOffset() }

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var velocityTracker: VelocityTracker? = null
    private var pointerId = 0
    private var downX = 0f
    private var downY = 0f
    private var lastY = 0f
    private var direction = Direction.UNDECIDED
    private var bouncing = false
    private var absorbed = false

    private enum class Direction { UNDECIDED, VERTICAL, HORIZONTAL }

    init {
        overScrollMode = View.OVER_SCROLL_NEVER
    }

    /**
     * ScrollView leaves the bottom padding out, so canScrollVertically() reported the end while
     * the padding, where the dock sits, could still be scrolled.
     */
    override fun computeVerticalScrollRange(): Int =
        super.computeVerticalScrollRange() + if (childCount > 0) paddingBottom else 0

    private fun applyOffset() {
        val translation = topEdge.offset - bottomEdge.offset
        for (index in 0 until childCount) {
            getChildAt(index).translationY = translation
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val tracker = velocityTracker ?: VelocityTracker.obtain().also { velocityTracker = it }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                tracker.clear()
                tracker.addMovement(event)
                pointerId = event.getPointerId(0)
                downX = event.x
                downY = event.y
                lastY = event.y
                direction = Direction.UNDECIDED
                absorbed = false
                topEdge.stop()
                bottomEdge.stop()
                // Touching a bounce in flight catches it instead of tapping a row.
                bouncing = topEdge.offset + bottomEdge.offset > touchSlop
                if (bouncing) {
                    return true
                }
                topEdge.reset()
                bottomEdge.reset()
            }
            MotionEvent.ACTION_MOVE -> {
                tracker.addMovement(event)
                val index = event.findPointerIndex(pointerId).coerceAtLeast(0)
                val y = event.getY(index)
                val delta = y - lastY
                lastY = y
                if (direction == Direction.UNDECIDED) {
                    val totalX = abs(event.getX(index) - downX)
                    val totalY = abs(y - downY)
                    if (totalX > touchSlop || totalY > touchSlop) {
                        direction =
                            if (totalY >= totalX) Direction.VERTICAL else Direction.HORIZONTAL
                    }
                }
                if (!bouncing && direction == Direction.VERTICAL &&
                    ((delta > 0f && !canScrollVertically(-1)) ||
                        (delta < 0f && !canScrollVertically(1)))) {
                    bouncing = true
                    // Lets go of the pressed row and of the ScrollView's own drag.
                    val cancel = MotionEvent.obtain(event)
                    cancel.action = MotionEvent.ACTION_CANCEL
                    super.dispatchTouchEvent(cancel)
                    cancel.recycle()
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                if (bouncing) {
                    drag(delta)
                    return true
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (event.getPointerId(event.actionIndex) == pointerId) {
                    val next = if (event.actionIndex == 0) 1 else 0
                    pointerId = event.getPointerId(next)
                    lastY = event.getY(next)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (bouncing) {
                    bouncing = false
                    tracker.addMovement(event)
                    tracker.computeCurrentVelocity(1000)
                    val velocity = tracker.getYVelocity(pointerId)
                    when {
                        topEdge.offset > 0f -> topEdge.bounce(velocity)
                        bottomEdge.offset > 0f -> bottomEdge.bounce(-velocity)
                        event.actionMasked == MotionEvent.ACTION_UP -> fling(-velocity.toInt())
                    }
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(event)
    }

    private fun drag(delta: Float) {
        when {
            topEdge.offset > 0f -> topEdge.pull(delta)
            bottomEdge.offset > 0f -> bottomEdge.pull(-delta)
            delta > 0f && !canScrollVertically(-1) -> topEdge.pull(delta)
            delta < 0f && !canScrollVertically(1) -> bottomEdge.pull(-delta)
            else -> scrollBy(0, -delta.toInt())
        }
    }

    override fun fling(velocityY: Int) {
        absorbed = false
        super.fling(velocityY)
    }

    /** A fling that reaches an edge carries on into the bounce. */
    override fun overScrollBy(
        deltaX: Int,
        deltaY: Int,
        scrollX: Int,
        scrollY: Int,
        scrollRangeX: Int,
        scrollRangeY: Int,
        maxOverScrollX: Int,
        maxOverScrollY: Int,
        isTouchEvent: Boolean
    ): Boolean {
        if (!isTouchEvent && !absorbed && !bouncing) {
            val refreshRate = display?.refreshRate ?: 60f
            if (deltaY < 0 && scrollY + deltaY < 0) {
                absorbed = true
                topEdge.bounce(-deltaY * refreshRate)
            } else if (deltaY > 0 && scrollY + deltaY > scrollRangeY) {
                absorbed = true
                bottomEdge.bounce(deltaY * refreshRate)
            }
        }
        return super.overScrollBy(
            deltaX, deltaY, scrollX, scrollY, scrollRangeX, scrollRangeY, maxOverScrollX, 0,
            isTouchEvent
        )
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()

        topEdge.reset()
        bottomEdge.reset()
        velocityTracker?.recycle()
        velocityTracker = null
    }
}
