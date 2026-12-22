/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.animation.Animator
import android.animation.TimeAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.LinearLayout
import com.example.liquidglass.LiquidGlassTabBar
import com.example.liquidglass.LiquidGlassView
import java.lang.reflect.Field
import kotlin.math.abs

/**
 * Moves the glass tab bar's lens with springs ([LensDroplet]) instead of the library's fixed
 * timeline, and handles the bar's touches with the library's own rules (tap a tab, or drag and
 * release over one). Redraws only while the lens moves, like the library does.
 */
@SuppressLint("ClickableViewAccessibility")
class LensMotion private constructor(
    private val bar: LiquidGlassTabBar,
    private val lens: LiquidGlassView,
    private val row: LinearLayout,
    private val libraryAnimator: Field
) : View.OnTouchListener {
    private val droplet = LensDroplet()
    private val touchSlop = ViewConfiguration.get(bar.context).scaledTouchSlop
    private val animator = TimeAnimator().apply {
        setTimeListener { _, _, delta -> onFrame(delta / 1000f) }
    }
    private var placed = false
    private var downX = 0f
    private var dragging = false
    private var dragX = 0f

    init {
        bar.setOnTouchListener(this)
        // The bar puts the lens back on its tab in every layout pass.
        bar.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> onBarLayout() }
        bar.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}

            override fun onViewDetachedFromWindow(v: View) {
                dragging = false
                animator.cancel()
                placed = false
            }
        })
    }

    /** Selects a tab in the bar (which reports it) and lets the lens glide there. */
    fun select(index: Int) {
        bar.selectedIndex = index
        stopLibraryAnimation()
        dragging = false
        droplet.setPressed(false)
        val target = tabLeft(bar.selectedIndex)
        if (target == null) {
            placed = false
            return
        }
        if (!placed || !bar.isShown || !animationsEnabled()) {
            snapTo(target)
            return
        }
        droplet.slideTo(target)
        apply()
        start()
    }

    override fun onTouch(view: View, event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                dragging = false
                droplet.setPressed(true)
                start()
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && abs(event.x - downX) > touchSlop) {
                    dragging = true
                }
                if (dragging && lens.width > 0) {
                    dragX = event.x
                    val reach = lens.width / 2f
                    droplet.follow(
                        (event.x - reach).coerceIn(row.left - reach, row.right - reach)
                    )
                    start()
                }
            }
            MotionEvent.ACTION_UP -> {
                val index = tabAt(if (dragging) dragX else event.x)
                if (index >= 0) {
                    select(index)
                }
            }
            MotionEvent.ACTION_CANCEL -> select(bar.selectedIndex)
        }
        return true
    }

    private fun tabAt(x: Float): Int =
        (0 until row.childCount).minByOrNull {
            val tab = row.getChildAt(it)
            abs(row.left + tab.left + tab.width / 2f - x)
        } ?: -1

    private fun tabLeft(index: Int): Float? {
        val tab = row.getChildAt(index) ?: return null
        return if (tab.width > 0) (row.left + tab.left).toFloat() else null
    }

    private fun onBarLayout() {
        val target = tabLeft(bar.selectedIndex) ?: return
        if (animator.isStarted) {
            if (!dragging) {
                droplet.slideTo(target)
            }
            apply()
        } else {
            snapTo(target)
        }
    }

    private fun snapTo(target: Float) {
        animator.cancel()
        droplet.snapTo(target)
        placed = true
        apply()
    }

    private fun start() {
        if (!placed || animator.isStarted) {
            return
        }
        if (animationsEnabled()) {
            animator.start()
        } else {
            // Without animations the lens still follows the finger, one step per touch event.
            while (step(STILL_FRAME)) {
                // Runs the springs to their end at once.
            }
            apply()
        }
    }

    private fun onFrame(seconds: Float) {
        val moving = step(seconds)
        apply()
        if (!moving) {
            animator.cancel()
        }
    }

    private fun step(seconds: Float): Boolean {
        val height = lens.height
        return droplet.step(
            seconds, lens.width.toFloat(), row.left.toFloat(), row.right.toFloat(),
            if (height > 0) (bar.height.toFloat() / height).coerceAtLeast(1f) else 1f
        )
    }

    private fun apply() {
        lens.scaleX = droplet.scaleX
        lens.scaleY = droplet.scaleY
        lens.translationX = droplet.x - lens.left
        // What the lens refracts depends on where it is.
        lens.invalidate()
    }

    private fun stopLibraryAnimation() {
        try {
            (libraryAnimator.get(bar) as? Animator)?.cancel()
        } catch (_: ReflectiveOperationException) {
        }
    }

    companion object {
        private const val STILL_FRAME = 0.03f

        fun animationsEnabled(): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled()

        /** Null when the library no longer looks as expected; the bar then moves its own lens. */
        fun attach(bar: LiquidGlassTabBar): LensMotion? {
            return try {
                val lensField = LiquidGlassTabBar::class.java.getDeclaredField("droplet")
                lensField.isAccessible = true
                val animatorField =
                    LiquidGlassTabBar::class.java.getDeclaredField("settleAnimator")
                animatorField.isAccessible = true
                val lens = lensField.get(bar) as? LiquidGlassView ?: return null
                val row = (0 until bar.childCount).map { bar.getChildAt(it) }
                    .firstOrNull { it is LinearLayout } as? LinearLayout ?: return null
                LensMotion(bar, lens, row, animatorField)
            } catch (_: ReflectiveOperationException) {
                null
            }
        }
    }
}
