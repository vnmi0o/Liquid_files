/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.preview

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Rect
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.OverScroller
import androidx.core.animation.doOnEnd
import androidx.recyclerview.widget.RecyclerView
import me.zhanghai.android.files.adaptive.GlassStyle
import kotlin.math.abs
import kotlin.math.max

/**
 * Lets a vertical [list] be pinched and double-tapped larger and moved about in every direction.
 * At its normal size, where a page fits on screen, the list gets its touches untouched.
 */
internal class ZoomListLayout(
    context: Context,
    val list: RecyclerView
) : FrameLayout(context) {
    var onTap: (() -> Unit)? = null

    /** Something else of the list is shown than before. */
    var onMoved: (() -> Unit)? = null

    /** Zooming and panning have come to rest. */
    var onSettled: (() -> Unit)? = null

    var zoom = 1f
        private set
    private var panX = 0f
    private var panY = 0f

    /** LIST: the list has it. RELEASED: a double tap is zooming. */
    private enum class Gesture { LIST, PAN, RELEASED }

    private var gesture = Gesture.LIST
    private var isTouched = false
    private var hasPinched = false
    private var isDragging = false
    private var isStoppingFling = false
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f

    private var scrolled = 0
    private var animator: ValueAnimator? = null
    private val scroller = OverScroller(context)
    private var flungX = 0
    private var flungY = 0
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val margin = MARGIN_DP * context.resources.displayMetrics.density

    private val settled = Runnable { onSettled?.invoke() }

    private val flingStep = object : Runnable {
        override fun run() {
            if (!scroller.computeScrollOffset()) {
                settle()
                return
            }
            val dx = scroller.currX - flungX
            val dy = scroller.currY - flungY
            flungX = scroller.currX
            flungY = scroller.currY
            if ((dx != 0 || dy != 0) && !panBy(dx.toFloat(), dy.toFloat())) {
                scroller.forceFinished(true)
                settle()
                return
            }
            postOnAnimation(this)
        }
    }

    private val taps = GestureDetector(
        context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (!isStoppingFling) {
                    onTap?.invoke()
                }
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                gesture = Gesture.RELEASED
                parent?.requestDisallowInterceptTouchEvent(true)
                animateZoom(
                    if (zoom != 1f) 1f else ZoomMath.doubleTapZoom(fitWidthZoom()), e.x, e.y
                )
                return true
            }

            override fun onFling(
                e1: MotionEvent?,
                e2: MotionEvent,
                velocityX: Float,
                velocityY: Float
            ): Boolean {
                if (gesture != Gesture.PAN || !isDragging || hasPinched) {
                    return false
                }
                flungX = 0
                flungY = 0
                scroller.fling(
                    0, 0, velocityX.toInt(), velocityY.toInt(), -FLING_RANGE, FLING_RANGE,
                    -FLING_RANGE, FLING_RANGE
                )
                postOnAnimation(flingStep)
                return true
            }
        }
    ).apply { setIsLongpressEnabled(false) }

    private val pinch = ScaleGestureDetector(
        context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                if (gesture == Gesture.PAN) {
                    zoomTo(zoom * detector.scaleFactor, detector.focusX, detector.focusY)
                }
                return true
            }
        }
    ).apply { isQuickScaleEnabled = false }

    init {
        list.pivotX = 0f
        list.pivotY = 0f
        addView(
            list, LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                scrolled += dy
                onMoved?.invoke()
            }
        })
    }

    /** A page that came late, after everything had come to rest, still wants its details. */
    fun settleIfIdle() {
        if (zoom > 1f && !isTouched && scroller.isFinished && animator?.isStarted != true) {
            settle()
        }
    }

    fun reset() {
        stopMotion()
        removeCallbacks(settled)
        if (zoom != 1f) {
            show(1f, 0f, if (zoom > 1f) panY / zoom else 0f)
            onSettled?.invoke()
        }
    }

    /** The part of [child], a child of the list, that is on screen; false when that is nothing. */
    fun getVisiblePart(child: View, part: Rect): Boolean {
        val columns = ZoomMath.visiblePart(child.x, child.x + child.width, panX, width, zoom)
        val rows = ZoomMath.visiblePart(child.y, child.y + child.height, panY, height, zoom)
        if (columns == null || rows == null) {
            return false
        }
        part.set(
            columns.first, rows.first, columns.last.coerceAtMost(child.width),
            rows.last.coerceAtMost(child.height)
        )
        return !part.isEmpty
    }

    /** The adapter position of the page being read, or [RecyclerView.NO_POSITION]. */
    fun findCurrentPosition(): Int {
        val count = list.adapter?.itemCount ?: 0
        val isAtStart = (zoom <= 1f || panY >= 0f) && !list.canScrollVertically(-1)
        val isAtEnd = (zoom <= 1f || panY <= ZoomMath.minPan(height, zoom) + 1f) &&
            !list.canScrollVertically(1)
        return when {
            count == 0 || height == 0 -> RecyclerView.NO_POSITION
            isAtStart -> 0
            isAtEnd -> count - 1
            else -> {
                val middle = (height / 2f - panY) / zoom
                list.findChildViewUnder(list.width / 2f, middle)
                    ?.let { list.getChildAdapterPosition(it) } ?: RecyclerView.NO_POSITION
            }
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        isTouched = event.actionMasked != MotionEvent.ACTION_UP &&
            event.actionMasked != MotionEvent.ACTION_CANCEL
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isStoppingFling = !scroller.isFinished ||
                    list.scrollState != RecyclerView.SCROLL_STATE_IDLE
                stopMotion()
                removeCallbacks(settled)
                hasPinched = false
                isDragging = false
                downX = event.x
                downY = event.y
                // Also below 1, when a touch stops the way back.
                gesture = if (zoom != 1f) Gesture.PAN else Gesture.LIST
                if (gesture == Gesture.PAN) {
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (gesture == Gesture.LIST) {
                    cancelList(event)
                    parent?.requestDisallowInterceptTouchEvent(true)
                    gesture = Gesture.PAN
                }
                hasPinched = true
                isDragging = true
                rememberFocus(event, -1)
            }
            MotionEvent.ACTION_POINTER_UP -> rememberFocus(event, event.actionIndex)
            MotionEvent.ACTION_MOVE -> if (gesture == Gesture.PAN) onPan(event)
        }
        pinch.onTouchEvent(event)
        taps.onTouchEvent(event)
        if (gesture == Gesture.LIST) {
            super.dispatchTouchEvent(event)
        } else if (gesture == Gesture.PAN && (event.actionMasked == MotionEvent.ACTION_UP ||
                event.actionMasked == MotionEvent.ACTION_CANCEL)) {
            if (zoom < SNAP_BACK_ZOOM) {
                animateZoom(1f, width / 2f, height / 2f)
            } else if (scroller.isFinished) {
                settle()
            }
        }
        return true
    }

    private fun cancelList(event: MotionEvent) {
        val cancel = MotionEvent.obtain(event)
        cancel.action = MotionEvent.ACTION_CANCEL
        super.dispatchTouchEvent(cancel)
        cancel.recycle()
        list.stopScroll()
    }

    private fun onPan(event: MotionEvent) {
        if (!isDragging) {
            if (abs(event.x - downX) <= touchSlop && abs(event.y - downY) <= touchSlop) {
                return
            }
            isDragging = true
            rememberFocus(event, -1)
            return
        }
        val oldX = lastX
        val oldY = lastY
        rememberFocus(event, -1)
        panBy(lastX - oldX, lastY - oldY)
    }

    /** The middle of the fingers, without the one at [exceptIndex]. */
    private fun rememberFocus(event: MotionEvent, exceptIndex: Int) {
        var x = 0f
        var y = 0f
        var count = 0
        for (index in 0 until event.pointerCount) {
            if (index != exceptIndex) {
                x += event.getX(index)
                y += event.getY(index)
                ++count
            }
        }
        if (count > 0) {
            lastX = x / count
            lastY = y / count
        }
    }

    private fun zoomTo(newZoom: Float, focusX: Float, focusY: Float) {
        val clamped = ZoomMath.coerceZoom(newZoom, fitWidthZoom())
        // By way of 1, so that the list is left scrolled to what was on screen.
        if (zoom > 1f && clamped < 1f) {
            zoomTo(1f, focusX, focusY)
        } else if (zoom < 1f && clamped >= 1f) {
            show(1f, 0f, 0f)
        }
        show(
            clamped, ZoomMath.panForZoom(panX, focusX, zoom, clamped),
            ZoomMath.panForZoom(panY, focusY, zoom, clamped)
        )
    }

    /** The width of the widest page at hand; the pages lie in the middle of the list. */
    private fun pageWidth(): Int {
        var widest = 0
        for (index in 0 until list.childCount) {
            widest = max(widest, list.getChildAt(index).width)
        }
        return if (widest > 0) widest else width
    }

    private fun fitWidthZoom(): Float =
        ((width - 2 * margin) / pageWidth().coerceAtLeast(1)).coerceAtLeast(1f)

    /** Whether anything moved. */
    private fun panBy(dx: Float, dy: Float): Boolean {
        val oldX = panX
        val oldY = panY
        val scrolledBy = show(zoom, panX + dx, panY + dy)
        return scrolledBy != 0 || panX != oldX || panY != oldY
    }

    private fun show(newZoom: Float, x: Float, y: Float): Int {
        zoom = newZoom
        panX = ZoomMath.panAcross(x, width, zoom, (width - pageWidth()) / 2f, margin)
        val scroll = ZoomMath.scrollFor(y, height, zoom)
        scrolled = 0
        if (scroll != 0) {
            list.scrollBy(0, scroll)
        }
        val scrolledBy = scrolled
        panY = ZoomMath.panDown(y + scrolledBy * zoom, height, zoom)
        list.scaleX = zoom
        list.scaleY = zoom
        list.translationX = panX
        list.translationY = panY
        GlassStyle.wakeWindowOf(this)
        onMoved?.invoke()
        return scrolledBy
    }

    private fun animateZoom(target: Float, focusX: Float, focusY: Float) {
        stopMotion()
        animator = ValueAnimator.ofFloat(zoom, target).apply {
            duration = ZOOM_MILLIS
            interpolator = DecelerateInterpolator()
            addUpdateListener { zoomTo(it.animatedValue as Float, focusX, focusY) }
            doOnEnd {
                if (target == 1f && zoom == 1f) {
                    showWholePage()
                }
                settle()
            }
            start()
        }
    }

    /** Zooming leaves the list scrolled to anywhere; back at fit, a page is whole again. */
    private fun showWholePage() {
        val start = list.paddingTop
        val end = list.height - list.paddingBottom
        val page = (0 until list.childCount).map { list.getChildAt(it) }
            .minByOrNull { abs(it.top + it.bottom - start - end) } ?: return
        val scroll = ZoomMath.scrollToShow(page.top, page.bottom, start, end)
        if (scroll != 0) {
            list.smoothScrollBy(0, scroll)
        }
    }

    private fun stopMotion() {
        animator?.cancel()
        animator = null
        scroller.forceFinished(true)
        removeCallbacks(flingStep)
    }

    private fun settle() {
        removeCallbacks(settled)
        postDelayed(settled, SETTLE_MILLIS)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)

        if (zoom != 1f) {
            // Not during layout, when the list cannot scroll.
            post { reset() }
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()

        stopMotion()
        removeCallbacks(settled)
    }

    private companion object {
        const val MARGIN_DP = 16
        const val SNAP_BACK_ZOOM = 1.05f
        const val ZOOM_MILLIS = 220L
        const val SETTLE_MILLIS = 100L
        const val FLING_RANGE = 1_000_000
    }
}
