/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.preview

import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.ColorDrawable
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import me.zhanghai.android.files.R
import me.zhanghai.android.files.adaptive.GlassStyle
import me.zhanghai.android.files.ui.RubberBand
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Places the preview card over a dimmed screen and lets it be dragged down and away, by its header
 * always and by its contents when these have no use for the drag.
 */
class PreviewSheetLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {
    /** The card has left the screen. */
    var onDismissed: (() -> Unit)? = null

    var canDragContent: () -> Boolean = { false }

    /** Told how much of the card's end is under the navigation bar. */
    var onBottomInsetChanged: ((Int) -> Unit)? = null

    /** Until this uptime a touch is the second tap on the file in the list below. */
    var doubleTapDeadline = 0L

    /** Returns whether the file is being opened, after which the card takes no more touches. */
    var onDoubleTap: (() -> Boolean)? = null
    private var isDoubleTapped = false
    private var isOpening = false

    private lateinit var cardView: View
    private lateinit var headerView: View
    private var headerPaddingTop = 0

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val scrim = ColorDrawable(Color.BLACK).apply { alpha = 0 }

    private var insetTop = 0
    private var insetBottom = 0
    private var card = PreviewLayoutMath.Card(0, 0, 0, 0, false)

    private enum class Touch { IGNORED, SCRIM, HEADER, CONTENT, DRAGGING }

    private var touch = Touch.IGNORED
    private var downX = 0f
    private var downY = 0f
    private var pointerId = 0
    private var velocityTracker: VelocityTracker? = null

    private var animation: SpringAnimation? = null
    private var isEntering = false
    private var isDismissing = false

    /** From where the card is fully up to where it is off the screen. */
    private val travel: Float
        get() = (height - card.top).toFloat().coerceAtLeast(1f)

    init {
        background = scrim
        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            if (bars.top != insetTop || bars.bottom != insetBottom) {
                insetTop = bars.top
                insetBottom = bars.bottom
                requestLayout()
            }
            insets
        }
    }

    override fun onFinishInflate() {
        super.onFinishInflate()

        cardView = findViewById(R.id.previewCard)
        headerView = findViewById(R.id.previewHeader)
        headerPaddingTop = headerView.paddingTop
        cardView.clipToOutline = true
        cardView.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                val radius = if (card.isFullScreen) 0f else CORNER_DP * density
                outline.setRoundRect(0, 0, view.width, view.height, radius)
            }
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        val newCard = PreviewLayoutMath.card(width, height, insetTop, insetBottom, density)
        if (newCard != card) {
            card = newCard
            cardView.invalidateOutline()
        }
        onBottomInsetChanged?.invoke(if (card.isFullScreen) insetBottom else 0)
        headerView.updatePadding(
            top = headerPaddingTop + if (card.isFullScreen) insetTop else 0
        )
        cardView.measure(
            MeasureSpec.makeMeasureSpec(card.width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(card.height, MeasureSpec.EXACTLY)
        )
        setMeasuredDimension(width, height)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        cardView.layout(card.left, card.top, card.left + card.width, card.top + card.height)
        if (isEntering) {
            isEntering = false
            move(travel)
            animateTo(0f, 0f)
        }
    }

    /** Slides the card in from below once it is laid out. */
    fun enter() {
        isEntering = true
        requestLayout()
    }

    /** Shows the card at once, after a rotation. */
    fun show() {
        move(0f)
    }

    fun dismiss(velocity: Float = 0f) {
        if (isDismissing) {
            return
        }
        isDismissing = true
        animateTo(travel, velocity)
    }

    private fun move(translation: Float) {
        cardView.translationY = translation
        updateScrim(translation)
    }

    private fun updateScrim(translation: Float) {
        val shown = 1f - (translation / travel).coerceIn(0f, 1f)
        scrim.alpha = (shown * MAX_SCRIM * 255).roundToInt()
    }

    private fun animateTo(translation: Float, velocity: Float) {
        animation?.cancel()
        val newAnimation =
            SpringAnimation(cardView, DynamicAnimation.TRANSLATION_Y, translation)
        newAnimation.spring
            .setStiffness(STIFFNESS)
            .setDampingRatio(SpringForce.DAMPING_RATIO_NO_BOUNCY)
        // A flick back up must not lift a full-screen card off the bottom edge.
        if (card.isFullScreen) {
            newAnimation.setMinValue(0f)
        }
        newAnimation.setStartVelocity(velocity)
        newAnimation.addUpdateListener { _, value, _ -> updateScrim(value) }
        newAnimation.addEndListener { _, canceled, _, _ ->
            if (!canceled && isDismissing) {
                // Not in the middle of an animation frame, as this removes the window.
                post { onDismissed?.invoke() }
            }
        }
        animation = newAnimation
        newAnimation.start()
    }

    /**
     * Here rather than in onInterceptTouchEvent(), because the zoomable image forbids intercepting
     * as soon as it is touched.
     */
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        // Zooming and dragging only transform views, which the glass does not notice by itself.
        GlassStyle.wakeWindowOf(this)
        if (event.actionMasked == MotionEvent.ACTION_DOWN && !isOpening) {
            isDoubleTapped = event.eventTime <= doubleTapDeadline
            if (isDoubleTapped) {
                doubleTapDeadline = 0
                isOpening = onDoubleTap?.invoke() == true
            }
        }
        if (isDismissing || isDoubleTapped) {
            return true
        }
        val tracker = velocityTracker ?: VelocityTracker.obtain().also { velocityTracker = it }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                tracker.clear()
                tracker.addMovement(event)
                pointerId = event.getPointerId(0)
                downX = event.x
                downY = event.y
                val y = event.y - card.top - cardView.translationY
                val isInside = event.x >= card.left && event.x < card.left + card.width &&
                    y >= 0 && y < card.height
                touch = when {
                    !isInside -> Touch.SCRIM
                    y < headerView.bottom -> Touch.HEADER
                    canDragContent() -> Touch.CONTENT
                    else -> Touch.IGNORED
                }
                super.dispatchTouchEvent(event)
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                // A pinch.
                if (touch != Touch.DRAGGING) {
                    touch = Touch.IGNORED
                }
            }
            MotionEvent.ACTION_MOVE -> {
                tracker.addMovement(event)
                val index = event.findPointerIndex(pointerId)
                if (index != -1 && onMove(event, event.getX(index), event.getY(index))) {
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val lastTouch = touch
                touch = Touch.IGNORED
                if (lastTouch == Touch.DRAGGING) {
                    tracker.addMovement(event)
                    onRelease(tracker, event.actionMasked == MotionEvent.ACTION_CANCEL)
                    return true
                }
                if (lastTouch == Touch.SCRIM && event.actionMasked == MotionEvent.ACTION_UP) {
                    dismiss()
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(event)
    }

    /** Whether the drag belongs to the card. */
    private fun onMove(event: MotionEvent, x: Float, y: Float): Boolean {
        val dx = x - downX
        val dy = y - downY
        if (touch == Touch.DRAGGING) {
            val offset = when {
                dy >= 0 -> dy
                card.isFullScreen -> 0f
                else -> -RubberBand.offset(-dy, height * 0.2f)
            }
            move(offset)
            return true
        }
        if (touch == Touch.IGNORED || (abs(dx) <= touchSlop && abs(dy) <= touchSlop)) {
            return false
        }
        val isCardDrag = abs(dy) > abs(dx) * 1.2f &&
            (touch == Touch.HEADER || (touch == Touch.CONTENT && dy > 0))
        if (!isCardDrag) {
            touch = Touch.IGNORED
            return false
        }
        val cancel = MotionEvent.obtain(event)
        cancel.action = MotionEvent.ACTION_CANCEL
        super.dispatchTouchEvent(cancel)
        cancel.recycle()
        animation?.cancel()
        // Continues from here, so the card does not jump by the slop.
        downY = y - cardView.translationY
        touch = Touch.DRAGGING
        return true
    }

    private fun onRelease(tracker: VelocityTracker, isCanceled: Boolean) {
        tracker.computeCurrentVelocity(1000)
        val velocity = tracker.getYVelocity(pointerId)
        val isFarEnough = cardView.translationY > card.height * 0.25f && velocity >= 0
        val isFlung = velocity > FLING_DP * density && cardView.translationY > 0
        if (!isCanceled && (isFarEnough || isFlung)) {
            dismiss(velocity)
        } else {
            animateTo(0f, if (isCanceled) 0f else velocity)
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()

        animation?.cancel()
        velocityTracker?.recycle()
        velocityTracker = null
    }

    private companion object {
        const val CORNER_DP = 28
        const val MAX_SCRIM = 0.45f
        const val STIFFNESS = 380f
        const val FLING_DP = 900
    }
}
