/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.animation.ValueAnimator
import android.graphics.Rect
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.appcompat.content.res.AppCompatResources
import com.example.liquidglass.LiquidGlassView
import me.zhanghai.android.files.R

/**
 * Collapses the bottom pill into one glass circle (the selected tab) while the user scrolls down,
 * and brings it back when they scroll up or tap the circle.
 */
class DockCollapse(
    private val root: ViewGroup,
    private val pill: ShellPill,
    backdrop: View
) {
    private val context = root.context
    private val density = context.resources.displayMetrics.density
    private val size = context.resources.getDimensionPixelSize(R.dimen.pill_height)
    private val tracker = DockScrollTracker(SCROLL_THRESHOLD_DP * density)
    private val rect = Rect()

    private var tabs = emptyList<PillTabBar.Tab>()
    private var tracking = false
    private var holding = false
    private var forwarding = false
    private var forwardDownTime = 0L
    private val pillLocation = IntArray(2)
    private val holdRunnable = Runnable { onHold() }
    private var hostVisible = true
    private var progress = 0f
    private var lastRawX = 0f
    private var lastRawY = 0f
    private var wantForward = false
    private var animator: ValueAnimator? = null

    var collapsed = false
        private set

    var selectedTabId: Int = View.NO_ID
        set(value) {
            field = value
            tabs.firstOrNull { it.id == value }?.let {
                icon.setImageDrawable(AppCompatResources.getDrawable(context, it.icon))
            }
        }

    private val icon = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private val circle = LiquidGlassView(context).apply {
        cornerRadius = size / 2f
        GlassStyle.applyNav(this, backdrop)
        GlassStyle.lift(this)
        val padding = size / 4
        addView(icon, FrameLayout.LayoutParams(size, size).apply {
            setMargins(0, 0, 0, 0)
        })
        icon.setPadding(padding, padding, padding, padding)
        icon.setColorFilter(GlassStyle.glyphColor(this))
        contentDescription = context.getString(R.string.shell_dock_expand)
        isClickable = true
        isFocusable = true
        visibility = View.INVISIBLE
        alpha = 0f
        setOnClickListener { setCollapsed(false) }
    }

    init {
        val margin = context.resources.getDimensionPixelSize(R.dimen.pill_margin)
        root.addView(
            circle,
            FrameLayout.LayoutParams(size, size, Gravity.BOTTOM or Gravity.START).apply {
                marginStart = margin
            }
        )
    }

    fun setTabs(tabs: List<PillTabBar.Tab>) {
        this.tabs = tabs
        selectedTabId = selectedTabId
    }

    fun setHostVisible(visible: Boolean) {
        hostVisible = visible
        render()
    }

    fun onTouch(event: MotionEvent) {
        if (holding) {
            onHoldingTouch(event)
            return
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (collapsed && hostVisible && contains(circle, event)) {
                    holding = true
                    lastRawX = event.rawX
                    lastRawY = event.rawY
                    circle.postDelayed(holdRunnable, HOLD_MS)
                    return
                }
                val onPill = hostVisible && !collapsed && contains(pill.view, event)
                if (onPill) {
                    pill.setLensActive(true)
                }
                tracking = hostVisible && !onPill && !contains(circle, event)
                if (tracking) {
                    tracker.onDown(event.rawY)
                }
            }
            MotionEvent.ACTION_MOVE -> if (tracking) {
                when (tracker.onMove(event.rawY)) {
                    DockScrollTracker.Action.COLLAPSE -> setCollapsed(true)
                    DockScrollTracker.Action.EXPAND -> setCollapsed(false)
                    DockScrollTracker.Action.NONE -> {}
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                tracking = false
                pill.setLensActive(false)
            }
        }
    }

    /** Touch that began on the collapsed circle: hold to open, then carry on dragging over tabs. */
    private fun onHoldingTouch(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> if (forwarding) {
                forward(MotionEvent.ACTION_MOVE, event.eventTime, event.rawX, event.rawY)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                circle.removeCallbacks(holdRunnable)
                if (forwarding) {
                    forward(
                        if (event.actionMasked == MotionEvent.ACTION_UP) MotionEvent.ACTION_UP
                        else MotionEvent.ACTION_CANCEL,
                        event.eventTime, event.rawX, event.rawY
                    )
                }
                forwarding = false
                holding = false
                pill.setLensActive(false)
            }
        }
        lastRawX = event.rawX
        lastRawY = event.rawY
    }

    private fun onHold() {
        if (!holding) {
            return
        }
        setCollapsed(false)
        wantForward = true
        if (progress == 0f) {
            startForwarding()
        }
    }

    private fun startForwarding() {
        wantForward = false
        if (!holding) {
            return
        }
        forwarding = true
        forwardDownTime = SystemClock.uptimeMillis()
        pill.setLensActive(true)
        forward(MotionEvent.ACTION_DOWN, forwardDownTime, lastRawX, lastRawY)
    }

    private fun forward(action: Int, eventTime: Long, rawX: Float, rawY: Float) {
        pill.view.getLocationOnScreen(pillLocation)
        val synthetic = MotionEvent.obtain(
            forwardDownTime, eventTime, action, rawX - pillLocation[0], rawY - pillLocation[1], 0
        )
        pill.view.dispatchTouchEvent(synthetic)
        synthetic.recycle()
    }

    fun setCollapsed(collapsed: Boolean) {
        if (this.collapsed == collapsed) {
            return
        }
        this.collapsed = collapsed
        if (!collapsed && progress > 0f) {
            pill.setLensHidden(true)
        }
        animator?.cancel()
        val target = if (collapsed) 1f else 0f
        animator = ValueAnimator.ofFloat(progress, target).apply {
            duration = if (collapsed) 300 else 260
            interpolator = PathInterpolator(0.22f, 1f, 0.36f, 1f)
            addUpdateListener {
                progress = it.animatedValue as Float
                render()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (progress == 0f) {
                        pill.refreshLens()
                        pill.view.post { pill.refreshLens() }
                        pill.setLensHidden(false)
                    }
                    if (wantForward && progress == 0f) {
                        startForwarding()
                    }
                }
            })
            start()
        }
    }

    private fun render() {
        val pillView = pill.view
        val circleLp = circle.layoutParams as ViewGroup.MarginLayoutParams
        val pillBottom = (pillView.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin
        if (circleLp.bottomMargin != pillBottom) {
            circleLp.bottomMargin = pillBottom
            circle.layoutParams = circleLp
        }
        val width = pillView.width
        pillView.pivotX = 0f
        pillView.pivotY = pillView.height / 2f
        val ratio = if (width > 0) size.toFloat() / width else 1f
        pillView.scaleX = 1f - (1f - ratio) * progress
        pillView.alpha = 1f - (progress / PILL_FADE_END).coerceAtMost(1f)
        val circleAlpha = ((progress - CIRCLE_FADE_START) / (1f - CIRCLE_FADE_START))
            .coerceIn(0f, 1f)
        circle.alpha = circleAlpha
        circle.scaleX = 0.6f + 0.4f * progress
        circle.scaleY = 0.6f + 0.4f * progress
        circle.pivotX = 0f
        circle.pivotY = size / 2f
        val pillShown = hostVisible && progress < 1f
        // INVISIBLE, not GONE, so the screens behind keep the same bottom inset.
        if (hostVisible) {
            pillView.visibility = if (pillShown) View.VISIBLE else View.INVISIBLE
        }
        circle.visibility =
            if (hostVisible && progress > 0f) View.VISIBLE else View.INVISIBLE
    }

    private fun contains(view: View, event: MotionEvent): Boolean =
        view.getGlobalVisibleRect(rect) && rect.contains(event.rawX.toInt(), event.rawY.toInt())

    private companion object {
        const val SCROLL_THRESHOLD_DP = 50
        const val HOLD_MS = 130L
        const val PILL_FADE_END = 0.55f
        const val CIRCLE_FADE_START = 0.35f
    }
}
