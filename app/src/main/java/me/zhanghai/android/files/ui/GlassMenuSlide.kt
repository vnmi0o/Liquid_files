/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.core.graphics.ColorUtils
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * A finger sliding over an open [GlassMenu]. A highlight behind the rows springs from row to row
 * and leans towards the finger, a pull past an edge stretches the card ([stretchX], [stretchY],
 * in pixels), and letting go on a row clicks it. Everything that moves is a view property, so
 * neither the rows nor the glass are drawn again. Positions are in the card's resting place.
 */
internal class GlassMenuSlide(
    private val scroll: ScrollView,
    private val list: LinearLayout,
    private val rows: List<View>,
    glyph: Int,
    night: Boolean,
    private val isReadable: () -> Boolean,
    private val onStretch: () -> Unit
) {
    private val context = scroll.context
    private val density = context.resources.displayMetrics.density
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val animates = Settings.Global.getFloat(
        context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f
    ) != 0f

    private val highlight = Highlight(context).apply {
        background = GradientDrawable().apply {
            cornerRadius = 14 * density
            setColor(ColorUtils.setAlphaComponent(glyph, if (night) 0x2E else 0x1A))
        }
        alpha = 0f
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** What goes into the scroller: the rows with the highlight behind them. */
    val content: View = FrameLayout(context).apply {
        val margin = (6 * density).roundToInt()
        addView(
            highlight,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (48 * density).roundToInt()
            ).apply {
                leftMargin = margin
                rightMargin = margin
            }
        )
        addView(
            list,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
    }

    private val center = Spring(0.5f) { placeHighlight() }

    /** The highlight's height relative to its row's, while it changes to another row's height. */
    private val height = Spring(0.002f) { placeHighlight() }
    private val pullX = Spring(0.25f) { onStretch() }
    private val pullY = Spring(0.25f) { onStretch() }

    /** 1 while open; the closing menu takes the stretch back to 0 with it. */
    var stretchFraction = 1f
    val stretchX: Float
        get() = pullX.value * stretchFraction
    val stretchY: Float
        get() = pullY.value * stretchFraction

    val canScroll: Boolean
        get() = scroll.canScrollVertically(-1) || scroll.canScrollVertically(1)

    private var tops = IntArray(0)
    private var bottoms = IntArray(0)
    private var active = false
    private var moved = false
    private var entered = false
    private var canAutoScroll = false
    private var startX = 0f
    private var startY = 0f
    private var x = 0f
    private var y = 0f
    private var selected = -1

    private var scrolling = false
    private var scrollTime = 0L
    private var scrollRest = 0f
    private val scroller = Runnable { autoScroll() }

    /** A slide on the menu itself. */
    fun begin(x: Float, y: Float) {
        beginFrom(x, y)
        moved = true
        moveTo(x, y)
    }

    /**
     * A slide that starts on the button which opened the menu. Nothing is selected until the
     * finger moves, in case the menu opened under it.
     */
    fun beginFrom(x: Float, y: Float) {
        active = true
        moved = false
        entered = false
        canAutoScroll = false
        startX = x
        startY = y
        this.x = x
        this.y = y
    }

    fun moveTo(x: Float, y: Float) {
        if (!active) {
            return
        }
        this.x = x
        this.y = y
        moved = moved || hypot(x - startX, y - startY) > slop
        val zone = scrollZone()
        if (x >= 0f && x <= scroll.width && y >= 0f && y <= scroll.height) {
            entered = true
            // The way in from a button above or below crosses an edge, which must not scroll.
            canAutoScroll = canAutoScroll || (y > zone && y < scroll.height - zone)
        }
        updateSelection()
        updateStretch()
        if (!scrolling && scrollSpeed() != 0f) {
            scrolling = true
            scrollTime = AnimationUtils.currentAnimationTimeMillis()
            scrollRest = 0f
            scroll.postOnAnimation(scroller)
        }
    }

    /** The finger is gone; when [released] on a row, that row is clicked. */
    fun end(released: Boolean) {
        if (!active) {
            return
        }
        val row = rows.getOrNull(selected)
        active = false
        stopScrolling()
        pullX.to(0f, RETURN_STIFFNESS, RETURN_DAMPING)
        pullY.to(0f, RETURN_STIFFNESS, RETURN_DAMPING)
        if (released && row != null) {
            row.performClick()
        } else {
            select(-1)
        }
    }

    /** Freezes everything where it is, for the closing animation. */
    fun stop() {
        active = false
        stopScrolling()
        center.cancel()
        height.cancel()
        pullX.cancel()
        pullY.cancel()
    }

    /** The rows fade in while the menu opens and out while it closes; the highlight with them. */
    fun onRowsAlpha(alpha: Float) {
        highlight.setShown(alpha)
        if (active && selected == -1) {
            updateSelection()
        }
    }

    private fun autoScroll() {
        val speed = scrollSpeed()
        if (speed == 0f) {
            scrolling = false
            updateStretch()
            return
        }
        val now = AnimationUtils.currentAnimationTimeMillis()
        scrollRest += speed * SCROLL_DP * density * (now - scrollTime).coerceIn(0L, 32L) / 1000f
        scrollTime = now
        val step = scrollRest.toInt()
        scrollRest -= step
        if (step != 0) {
            scroll.scrollBy(0, step)
            updateSelection()
        }
        scroll.postOnAnimation(scroller)
    }

    private fun stopScrolling() {
        scrolling = false
        scroll.removeCallbacks(scroller)
    }

    private fun updateSelection() {
        val row = rowUnderFinger()
        select(row)
        if (row < 0) {
            return
        }
        val middle = (tops[row] + bottoms[row]) / 2f
        val reach = (bottoms[row] - tops[row]) / 2f
        val target = middle + (contentY() - middle).coerceIn(-reach, reach) * LEAN
        center.to(target, FOLLOW_STIFFNESS, FOLLOW_DAMPING)
    }

    private fun rowUnderFinger(): Int {
        val tolerance = EDGE_DP * density
        if (!active || !moved || !isReadable() || !findRows() ||
            x < -tolerance || x > scroll.width + tolerance ||
            y < -tolerance || y > scroll.height + tolerance) {
            return -1
        }
        val row = GlassMenuMath.rowAt(contentY(), tops, bottoms, tolerance)
        return if (row >= 0 && rows[row].isEnabled) row else -1
    }

    private fun contentY(): Float = y.coerceIn(0f, scroll.height.toFloat()) + scroll.scrollY

    private fun select(row: Int) {
        if (row == selected) {
            return
        }
        val before = selected
        selected = row
        if (row < 0) {
            highlight.fadeTo(0f, FADE_OUT_MS)
            return
        }
        scroll.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        val rowHeight = bottoms[row] - tops[row]
        val oldHeight = highlight.height
        if (rowHeight != oldHeight) {
            // Resized on the spot, without a layout pass, and scaled from the old size.
            highlight.layoutParams.height = rowHeight
            highlight.bottom = highlight.top + rowHeight
        }
        if (before < 0) {
            center.snap((tops[row] + bottoms[row]) / 2f)
            height.snap(APPEAR_SCALE)
            highlight.fadeTo(1f, FADE_IN_MS)
        } else if (rowHeight != oldHeight && rowHeight > 0) {
            height.snap(height.value * oldHeight / rowHeight)
        }
        height.to(1f, FOLLOW_STIFFNESS, FOLLOW_DAMPING)
    }

    private fun placeHighlight() {
        // Drawn out along its way like a drop, by how fast it goes.
        val stretch = GlassMenuMath.speedStretch(center.velocity, highlight.height.toFloat())
        highlight.translationY = center.value - highlight.top - highlight.height / 2f
        highlight.scaleY = height.value * (1f + stretch)
        highlight.scaleX = 1f - stretch * 0.18f
    }

    private fun updateStretch() {
        if (!animates || !active) {
            return
        }
        val pastX = if (entered) GlassMenuMath.past(x, scroll.width.toFloat()) else 0f
        // Where the list still scrolls, a finger past its end scrolls it instead.
        val pastY = if (entered && scrollSpeed() == 0f) {
            GlassMenuMath.past(y, scroll.height.toFloat())
        } else {
            0f
        }
        pullX.to(resist(pastX), PULL_STIFFNESS, PULL_DAMPING)
        pullY.to(resist(pastY), PULL_STIFFNESS, PULL_DAMPING)
    }

    private fun resist(past: Float): Float {
        val offset = RubberBand.offset(abs(past), STRETCH_DP * density)
        return if (past < 0f) -offset else offset
    }

    private fun scrollZone(): Float = minOf(SCROLL_ZONE_DP * density, scroll.height / 4f)

    private fun scrollSpeed(): Float {
        val tolerance = EDGE_DP * density
        if (!active || !moved || !canAutoScroll || x < -tolerance ||
            x > scroll.width + tolerance) {
            return 0f
        }
        val speed = GlassMenuMath.autoScroll(y, scroll.height.toFloat(), scrollZone())
        return if (speed != 0f && scroll.canScrollVertically(if (speed < 0f) -1 else 1)) {
            speed
        } else {
            0f
        }
    }

    /** The rows are laid out a frame after the menu is opened, and stay the same after that. */
    private fun findRows(): Boolean {
        if (tops.isEmpty() && list.height > 0) {
            tops = IntArray(rows.size) { rows[it].top }
            bottoms = IntArray(rows.size) { rows[it].bottom }
        }
        return tops.isNotEmpty()
    }

    private class Highlight(context: Context) : View(context) {
        private var strength = 0f
        private var rowsAlpha = 1f

        /** [value] is how visible the rows are. */
        fun setShown(value: Float) {
            if (rowsAlpha != value) {
                rowsAlpha = value
                animate().cancel()
                alpha = strength * value
            }
        }

        fun fadeTo(strength: Float, duration: Long) {
            this.strength = strength
            animate().alpha(strength * rowsAlpha).setDuration(duration).start()
        }

        // One flat shape: fading it needs no layer of its own.
        override fun hasOverlappingRendering(): Boolean = false
    }

    /** A value that springs to its target, and can be given a new one on the way. */
    private inner class Spring(minimumChange: Float, private val onChange: () -> Unit) {
        var value = 0f
            private set
        var velocity = 0f
            private set

        private val holder = FloatValueHolder(0f)
        private val force = SpringForce(0f)
        private val animation = SpringAnimation(holder).apply {
            spring = force
            setMinimumVisibleChange(minimumChange)
            addUpdateListener { _, newValue, newVelocity -> show(newValue, newVelocity) }
            addEndListener { _, canceled, newValue, _ ->
                if (!canceled) {
                    show(newValue, 0f)
                }
            }
        }

        fun to(target: Float, stiffness: Float, damping: Float) {
            if (!animates) {
                snap(target)
                return
            }
            if (!animation.isRunning && value == target) {
                return
            }
            force.setStiffness(stiffness)
            force.setDampingRatio(damping)
            animation.animateToFinalPosition(target)
        }

        fun snap(target: Float) {
            animation.cancel()
            animation.setStartVelocity(0f)
            holder.value = target
            show(target, 0f)
        }

        fun cancel() {
            animation.cancel()
        }

        private fun show(newValue: Float, newVelocity: Float) {
            value = newValue
            velocity = newVelocity
            onChange()
        }
    }

    private companion object {
        const val FOLLOW_STIFFNESS = 650f
        const val FOLLOW_DAMPING = 0.72f
        const val PULL_STIFFNESS = 900f
        const val PULL_DAMPING = 0.85f
        const val RETURN_STIFFNESS = 320f
        const val RETURN_DAMPING = 0.5f

        /** How much of its way off the row's middle the highlight follows the finger. */
        const val LEAN = 0.2f
        const val APPEAR_SCALE = 0.85f
        const val FADE_IN_MS = 90L
        const val FADE_OUT_MS = 160L
        const val EDGE_DP = 8
        const val STRETCH_DP = 28
        const val SCROLL_ZONE_DP = 40

        /** Per second, with the finger at the very edge. */
        const val SCROLL_DP = 480
    }
}
