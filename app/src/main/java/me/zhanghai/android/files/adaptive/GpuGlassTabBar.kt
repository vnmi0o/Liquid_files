/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.animation.ValueAnimator
import android.content.Context
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.content.res.ResourcesCompat
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import me.zhanghai.android.files.R
import kotlin.math.abs

/**
 * The bottom pill: a glass capsule with the tabs on it and a lens that sits behind the selected
 * tab. At rest the lens is a flat, lighter capsule; while a finger is down it becomes real glass
 * (refraction, colour fringe) that follows the finger on a springy, slightly stretchy motion and
 * settles on the tab it is released over.
 */
class GpuGlassTabBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs), ShellPill {
    private val density = resources.displayMetrics.density
    private val padding = (4 * density).toInt()

    private val inner = FrameLayout(context)
    private val background = GpuGlassView(context)
    private val row = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(padding, padding, padding, padding)
    }
    private val lens = GpuGlassView(context)

    private var tabs = emptyList<PillTabBar.Tab>()
    private var tabViews = emptyList<TextView>()
    private var selectedIndex = -1
    private var touching = false
    private var lensAnimator: SpringAnimation? = null
    private var dispersionAnimator: ValueAnimator? = null

    override val view: View
        get() = this

    override var selectedTabId: Int = View.NO_ID
        set(value) {
            field = value
            val index = tabs.indexOfFirst { it.id == value }
            if (index >= 0) {
                selectedIndex = index
                styleTabs()
                if (!touching) {
                    moveLensToSlot(index, animate = width > 0)
                }
            }
        }

    override var onTabClickListener: ((PillTabBar.Tab) -> Boolean)? = null

    init {
        clipChildren = false
        clipToPadding = false
        background.cornerRadiusPx = Float.MAX_VALUE
        GlassStyle.applyGpu(background)
        inner.addView(background, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        inner.addView(row, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        addView(inner, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        lens.cornerRadiusPx = Float.MAX_VALUE
        lens.flat = true
        lens.tintColor = FLAT_LENS_TINT
        addView(lens, LayoutParams(0, 0))
        isClickable = true
    }

    fun setBackdrop(backdrop: View) {
        background.backdrop = backdrop
        lens.backdrop = inner
    }

    override fun setTabs(tabs: List<PillTabBar.Tab>) {
        this.tabs = tabs
        row.removeAllViews()
        tabViews = tabs.map { tab ->
            TextView(context).apply {
                id = tab.id
                setText(tab.label)
                gravity = Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setTextColor(0xFFFFFFFF.toInt())
                typeface = ResourcesCompat.getFont(context, R.font.inter)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                maxLines = 1
                setPadding(0, 0, 0, (8 * density).toInt())
                compoundDrawablePadding = (2 * density).toInt()
                val icon = AppCompatResources.getDrawable(context, tab.icon)?.mutate()
                icon?.setBounds(0, 0, (26 * density).toInt(), (26 * density).toInt())
                setCompoundDrawables(null, icon, null, null)
                contentDescription = context.getString(tab.label)
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
            }.also { row.addView(it, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f)) }
        }
        selectedTabId = selectedTabId
    }

    override fun setLensHidden(hidden: Boolean) {
        lens.animate().cancel()
        if (hidden) {
            lens.alpha = 0f
        } else {
            lens.animate().alpha(1f).setDuration(140).start()
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (changed) {
            val lp = lens.layoutParams
            val w = slotWidth()
            val h = height - 2 * padding
            if (lp.width != w || lp.height != h) {
                lp.width = w
                lp.height = h
                lens.layoutParams = lp
            }
            lens.cornerRadiusPx = h / 2f
            background.cornerRadiusPx = height / 2f
            post { moveLensToSlot(selectedIndex, animate = false) }
        }
    }

    private fun slotWidth(): Int =
        if (tabs.isEmpty()) 0 else (width - 2 * padding) / tabs.size

    private fun slotLeft(index: Int): Float = (padding + index * slotWidth()).toFloat()

    private fun moveLensToSlot(index: Int, animate: Boolean) {
        if (index < 0 || tabs.isEmpty()) {
            return
        }
        lens.translationY = padding.toFloat()
        springLens(slotLeft(index), animate, stiff = false)
    }

    private fun springLens(target: Float, animate: Boolean, stiff: Boolean) {
        lensAnimator?.cancel()
        if (!animate) {
            lens.translationX = target
            lens.scaleX = 1f
            lens.scaleY = 1f
            return
        }
        lensAnimator = SpringAnimation(lens, DynamicAnimation.TRANSLATION_X).apply {
            spring = SpringForce(target).apply {
                stiffness = if (stiff) 1100f else 320f
                dampingRatio = if (stiff) 0.9f else 0.62f
            }
            addUpdateListener { _, _, velocity ->
                val stretch = (abs(velocity) / 9000f).coerceAtMost(0.2f)
                lens.scaleX = 1f + stretch
                lens.scaleY = 1f - stretch * 0.5f
            }
            addEndListener { _, _, _, _ ->
                lens.scaleX = 1f
                lens.scaleY = 1f
            }
            start()
        }
    }

    private fun styleTabs() {
        tabViews.forEachIndexed { index, tab ->
            tab.alpha = if (index == selectedIndex) 1f else 0.62f
            tab.compoundDrawables[1]?.alpha = 255
        }
    }

    private fun indexAt(x: Float): Int {
        val slot = slotWidth().coerceAtLeast(1)
        return ((x - padding) / slot).toInt().coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
    }

    private fun setLensGlass(active: Boolean) {
        dispersionAnimator?.cancel()
        if (active) {
            lens.flat = false
            lens.tintColor = GLASS_LENS_TINT
            lens.blurPx = 0f
            lens.refractionPx = 5 * density
            lens.bevelPx = 12 * density
            dispersionAnimator = ValueAnimator.ofFloat(lens.dispersion, 0.6f).apply {
                duration = 120
                addUpdateListener { lens.dispersion = it.animatedValue as Float }
                start()
            }
        } else {
            dispersionAnimator = ValueAnimator.ofFloat(lens.dispersion, 0f).apply {
                duration = 240
                startDelay = 120
                addUpdateListener { lens.dispersion = it.animatedValue as Float }
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        if (!touching) {
                            lens.flat = true
                            lens.tintColor = FLAT_LENS_TINT
                        }
                    }
                })
                start()
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (tabs.isEmpty()) {
            return false
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touching = true
                parent?.requestDisallowInterceptTouchEvent(true)
                setLensGlass(true)
                followFinger(event.x, stiff = false)
            }
            MotionEvent.ACTION_MOVE -> followFinger(event.x, stiff = true)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                touching = false
                val index = if (event.actionMasked == MotionEvent.ACTION_UP) {
                    indexAt(event.x)
                } else {
                    selectedIndex
                }
                commit(index)
                setLensGlass(false)
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    performClick()
                }
            }
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()

    private fun followFinger(x: Float, stiff: Boolean) {
        val left = (x - slotWidth() / 2f).coerceIn(
            slotLeft(0), slotLeft((tabs.size - 1).coerceAtLeast(0))
        )
        lens.translationY = padding.toFloat()
        springLens(left, animate = true, stiff = stiff)
    }

    private fun commit(index: Int) {
        if (index == selectedIndex || index !in tabs.indices) {
            moveLensToSlot(selectedIndex, animate = true)
            return
        }
        val tab = tabs[index]
        if (onTabClickListener?.invoke(tab) == true) {
            selectedTabId = tab.id
        } else {
            moveLensToSlot(index, animate = true)
        }
    }

    private companion object {
        const val FLAT_LENS_TINT = 0x2EFFFFFF
        const val GLASS_LENS_TINT = 0x14FFFFFF
        const val MATCH_PARENT = ViewGroup.LayoutParams.MATCH_PARENT
    }
}
