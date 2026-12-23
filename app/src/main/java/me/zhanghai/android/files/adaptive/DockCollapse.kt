/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.appcompat.content.res.AppCompatResources
import me.zhanghai.android.files.R

/**
 * Collapses the bottom pill into one glass circle (the selected tab, [DockCircle]) while the user
 * scrolls down, and brings it back when they scroll up or tap the circle. In between,
 * [DockMorphView] draws the dock as liquid blobs ([DockMorph]) and the glass views stay hidden.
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
    // Short of 1, where the hand-over maths below would divide nothing by nothing.
    private val overlayCoverage = when {
        GlassStyle.isSolid(context) -> 0.99f
        GlassStyle.isNight(root) -> 0.94f
        else -> 0.9f
    }

    private var tabs = emptyList<ShellPill.Tab>()
    private var tracking = false
    private var holding = false
    private var forwarding = false
    private var forwardDownTime = 0L
    private val pillLocation = IntArray(2)
    private val holdRunnable = Runnable { onHold() }
    private var hostVisible = true
    private var progress = 0f
    private var downRawX = 0f
    private var downRawY = 0f
    private var lastRawX = 0f
    private var lastRawY = 0f
    private var wantForward = false
    private var animator: ValueAnimator? = null

    // The running animation: where it started, where it goes, how far it is in time, and how
    // strongly the liquid overlay is drawn over (and the glass faded under) it.
    private var animFrom = 0f
    private var animTarget = 0f
    private var animTime = 0f
    private var animDuration = 1f
    private var animOvershoot = 0f
    private var animSpeed = 0f
    private var overlay = 0f

    private var tabIcons = emptyList<Drawable?>()
    private var iconStarts: FloatArray? = null
    private val rootLocation = IntArray(2)
    private val iconLocation = IntArray(2)

    var collapsed = false
        private set

    var selectedTabId: Int = View.NO_ID
        set(value) {
            field = value
            tabs.firstOrNull { it.id == value }?.let {
                dockCircle.icon.setImageDrawable(AppCompatResources.getDrawable(context, it.icon))
            }
        }

    private val dockCircle = DockCircle(
        root, backdrop, size, context.resources.getDimensionPixelSize(R.dimen.pill_margin)
    ) { setCollapsed(false) }
    private val circle: View
        get() = dockCircle.button

    private val morph = DockMorphView(context, backdrop).apply { visibility = View.INVISIBLE }

    init {
        root.addView(
            morph,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
    }

    fun setTabs(tabs: List<ShellPill.Tab>) {
        this.tabs = tabs
        val color = GlassStyle.glyphColor(root)
        tabIcons = tabs.map {
            AppCompatResources.getDrawable(context, it.icon)?.mutate()?.apply { setTint(color) }
        }
        iconStarts = null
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
                    dockCircle.setPressed(true)
                    downRawX = event.rawX
                    downRawY = event.rawY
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
                dockCircle.setPressed(false)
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
                dockCircle.setPressed(false)
                // The finger left before the pill finished opening: nothing to hand over.
                wantForward = false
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
        if (progress == 0f && animator == null) {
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
        // From where the finger came down, so that the lens goes to it if it has moved since.
        forward(MotionEvent.ACTION_DOWN, forwardDownTime, downRawX, downRawY)
        forward(MotionEvent.ACTION_MOVE, forwardDownTime, lastRawX, lastRawY)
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
        GlassStyle.wakeAll()
        if (collapsed) {
            wantForward = false
        }
        if (!collapsed && progress > 0f) {
            pill.setLensHidden(true)
        }
        val speed = if (animator != null) currentSpeed() else 0f
        // Cancel still calls onAnimationEnd; clearing the field first lets that call see it is stale.
        val previous = animator
        animator = null
        previous?.cancel()
        if (previous == null && progress <= 0f) {
            captureIconStarts()
        }
        val from = progress
        val target = if (collapsed) 1f else 0f
        val startOverlay = overlay
        val slow = DebugFlags.value("slow").toFloatOrNull()?.takeIf { it > 0f } ?: 1f
        animFrom = from
        animTarget = target
        animTime = 0f
        val anim = ValueAnimator.ofFloat(0f, 1f)
        animator = anim
        animDuration = (if (collapsed) COLLAPSE_MS else EXPAND_MS) * slow
        animOvershoot = if (collapsed) COLLAPSE_OVERSHOOT else EXPAND_OVERSHOOT
        animSpeed = (speed * animDuration).coerceIn(-MAX_SPEED, MAX_SPEED)
        anim.duration = animDuration.toLong()
        anim.interpolator = LinearInterpolator()
        anim.addUpdateListener {
            if (animator !== it) {
                return@addUpdateListener
            }
            val t = it.animatedValue as Float
            animTime = t
            progress = progressAt(t)
            overlay = (startOverlay + (1f - startOverlay) * DockMorph.smoothstep(0f, FADE_IN, t)) *
                (1f - DockMorph.smoothstep(FADE_OUT, 1f, t))
            render()
        }
        anim.addListener(object : AnimatorListenerAdapter() {
            private var canceled = false

            override fun onAnimationCancel(animation: Animator) {
                canceled = true
            }

            override fun onAnimationEnd(animation: Animator) {
                if (canceled || animator !== animation) {
                    return
                }
                animator = null
                progress = target
                overlay = 0f
                render()
                if (target == 0f) {
                    pill.refreshLens()
                    pill.view.post { pill.refreshLens() }
                    pill.setLensHidden(false)
                    if (wantForward) {
                        startForwarding()
                    }
                }
            }
        })
        anim.start()
    }

    private fun progressAt(time: Float): Float =
        DockMorph.travel(animFrom, animTarget, time, animOvershoot, animSpeed)

    /** In progress per millisecond, so that turning around midway does not stop first. */
    private fun currentSpeed(): Float =
        (progressAt(animTime + SPEED_STEP) - progressAt(animTime - SPEED_STEP)) /
            (2 * SPEED_STEP * animDuration)

    private fun render() {
        val pillView = pill.view
        dockCircle.setBottomMargin(
            (pillView.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin
        )
        val running = animator != null
        val pillAlpha: Float
        val circleAlpha: Float
        if (running) {
            // Before the midpoint the glass being left fades out; after it, the one being reached
            // fades in. The overlay is fully drawn in between, so the switch is never seen.
            val showPill = if (animTime < 0.5f) animFrom < 0.5f else animTarget < 0.5f
            val glass = glassAlpha(overlay)
            pillAlpha = if (showPill) glass else 0f
            circleAlpha = if (showPill) 0f else glass
        } else {
            pillAlpha = if (collapsed) 0f else 1f
            circleAlpha = if (collapsed) 1f else 0f
        }
        pillView.scaleX = 1f
        pillView.alpha = pillAlpha
        // INVISIBLE, not GONE, so the screens behind keep the same bottom inset.
        if (hostVisible) {
            pillView.visibility = if (pillAlpha > 0f) View.VISIBLE else View.INVISIBLE
        }
        dockCircle.setAlpha(if (hostVisible) circleAlpha else 0f)
        val showMorph = hostVisible && running && overlay > 0f && pillView.width > 0
        // Never GONE, or every collapse and expand would lay the screen out twice.
        morph.visibility = if (showMorph) View.VISIBLE else View.INVISIBLE
        if (showMorph) {
            updateMorph()
        }
    }

    /**
     * How much glass to keep under an overlay drawn at [strength], so the two together cover as
     * much as either alone and the hand-over does not blink.
     */
    private fun glassAlpha(strength: Float): Float {
        val a = overlayCoverage
        return ((1f - (1f - a) / (1f - a * strength)) / a).coerceIn(0f, 1f)
    }

    private fun updateMorph() {
        val pillView = pill.view
        // The maths runs left to right; the view mirrors the result for right to left layouts.
        val mirrored = isMirrored
        morph.mirrored = mirrored
        val left = (if (mirrored) root.width - pillView.right else pillView.left).toFloat()
        val width = pillView.width.toFloat()
        val radius = size / 2f
        val centerY = pillView.top + pillView.height / 2f
        val targetX = startOf(circle) + radius
        val count = tabs.size.coerceAtLeast(1)
        val blobs = DockMorph.blobs(progress, left, width, centerY, radius, targetX, count)
        val selected = tabs.indexOfFirst { it.id == selectedTabId }
        val starts = iconStarts
        val endSize = ICON_DP * density
        val icons = ArrayList<Pair<Drawable, DockMorph.Icon>>(tabIcons.size)
        for ((i, drawable) in tabIcons.withIndex()) {
            if (drawable == null || i >= blobs.size) {
                continue
            }
            val startX = starts?.get(3 * i) ?: (left + width * (i + 0.5f) / count)
            val startY = starts?.get(3 * i + 1) ?: centerY
            val startSize = starts?.get(3 * i + 2) ?: endSize
            icons += drawable to DockMorph.icon(
                progress, i, count, selected, blobs[i], radius, startX, startY, startSize, endSize
            )
        }
        morph.update(blobs, icons, overlay)
    }

    private val isMirrored: Boolean
        get() = root.layoutDirection == View.LAYOUT_DIRECTION_RTL

    /** The distance from the edge the tabs start at. */
    private fun startOf(view: View): Int =
        if (isMirrored) root.width - view.right else view.left

    /** Where the bar draws each tab's icon, so the liquid ones start exactly on top of them. */
    private fun captureIconStarts() {
        val bar = pill.view as? ViewGroup ?: return
        if (!bar.isShown || tabs.isEmpty()) {
            return
        }
        val found = ArrayList<ImageView>()
        collectIcons(bar, found)
        if (found.size != tabs.size) {
            iconStarts = null
            return
        }
        found.sortBy { view ->
            view.getLocationInWindow(iconLocation)
            if (isMirrored) -iconLocation[0] else iconLocation[0]
        }
        root.getLocationInWindow(rootLocation)
        val starts = FloatArray(3 * found.size)
        for ((i, view) in found.withIndex()) {
            view.getLocationInWindow(iconLocation)
            val x = iconLocation[0] - rootLocation[0] + view.width / 2f
            starts[3 * i] = if (isMirrored) root.width - x else x
            starts[3 * i + 1] = iconLocation[1] - rootLocation[1] + view.height / 2f
            val inner = minOf(
                view.width - view.paddingLeft - view.paddingRight,
                view.height - view.paddingTop - view.paddingBottom
            )
            starts[3 * i + 2] = inner.coerceAtLeast(1).toFloat()
        }
        iconStarts = starts
    }

    private fun collectIcons(view: View, out: MutableList<ImageView>) {
        when (view) {
            is ImageView -> if (view.isShown && view.drawable != null && view.width > 0) {
                out += view
            }
            is ViewGroup -> for (i in 0 until view.childCount) {
                collectIcons(view.getChildAt(i), out)
            }
        }
    }

    private fun contains(view: View, event: MotionEvent): Boolean =
        view.getGlobalVisibleRect(rect) && rect.contains(event.rawX.toInt(), event.rawY.toInt())

    private companion object {
        const val SCROLL_THRESHOLD_DP = 50
        const val HOLD_MS = 130L
        const val COLLAPSE_MS = 280L
        const val EXPAND_MS = 320L
        const val COLLAPSE_OVERSHOOT = 0.06f
        const val EXPAND_OVERSHOOT = 0.1f
        const val SPEED_STEP = 0.01f
        const val MAX_SPEED = 3f
        const val FADE_IN = 0.12f
        const val FADE_OUT = DockMorph.SETTLED
        const val ICON_DP = 24
    }
}
