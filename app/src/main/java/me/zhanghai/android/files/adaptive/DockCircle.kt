/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.animation.TimeAnimator
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import com.example.liquidglass.LiquidGlassView
import me.zhanghai.android.files.R

/** What the collapsed dock looks like: one glass circle with the selected tab. */
class DockCircle(
    private val root: ViewGroup,
    backdrop: View,
    private val size: Int,
    margin: Int,
    onExpand: () -> Unit
) {
    private val context = root.context
    private val density = context.resources.displayMetrics.density

    val icon = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        val padding = size / 4
        setPadding(padding, padding, padding, padding)
        setColorFilter(GlassStyle.glyphColor(root))
    }

    val button = FrameLayout(context).apply {
        addView(icon, FrameLayout.LayoutParams(size, size))
        contentDescription = context.getString(R.string.shell_dock_expand)
        isFocusable = true
        setOnClickListener { onExpand() }
    }

    private val glass = LiquidGlassView(context).apply {
        cornerRadius = size / 2f
        GlassStyle.applyNav(this, backdrop)
        GlassStyle.lift(this)
        enablePressEffect = false
        isClickable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private val views = arrayOf<View>(glass, button)

    private val press = Spring(PRESS_STIFFNESS, PRESS_DAMPING)
    private val pressAnimator = TimeAnimator().apply {
        setTimeListener { animation, _, delta ->
            press.step(delta / 1000f)
            if (press.isSettled(0.002f)) {
                press.snapTo(press.target)
                animation.cancel()
            }
            applyPress()
        }
    }

    init {
        // Above the glass, with no outline, so no second shadow.
        button.outlineProvider = null
        button.elevation = BUTTON_ELEVATION_DP * density
        for (view in views) {
            root.addView(
                view,
                FrameLayout.LayoutParams(size, size, Gravity.BOTTOM or Gravity.START).apply {
                    marginStart = margin
                }
            )
        }
        glass.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}

            override fun onViewDetachedFromWindow(v: View) {
                pressAnimator.cancel()
            }
        })
        setAlpha(0f)
    }

    fun setBottomMargin(bottom: Int) {
        for (view in views) {
            val params = view.layoutParams as ViewGroup.MarginLayoutParams
            if (params.bottomMargin != bottom) {
                params.bottomMargin = bottom
                view.layoutParams = params
            }
        }
    }

    /** Hidden views do not draw, so the glass samples nothing while the pill is open. */
    fun setAlpha(alpha: Float) {
        val visibility = if (alpha > 0f) View.VISIBLE else View.INVISIBLE
        for (view in views) {
            view.alpha = alpha
            view.visibility = visibility
        }
    }

    /** Makes the circle swell like a droplet while a finger is on it. */
    fun setPressed(pressed: Boolean) {
        val target = if (pressed) 1f else 0f
        if (press.target == target) {
            return
        }
        if (LensMotion.animationsEnabled()) {
            press.target = target
            if (!pressAnimator.isStarted) {
                pressAnimator.start()
            }
        } else {
            press.snapTo(target)
            applyPress()
        }
    }

    private fun applyPress() {
        val scale = 1f + PRESS_SWELL * press.value
        for (view in views) {
            view.scaleX = scale
            view.scaleY = scale
        }
    }

    private companion object {
        const val BUTTON_ELEVATION_DP = 9f
        const val PRESS_SWELL = 0.08f
        const val PRESS_STIFFNESS = 380f
        const val PRESS_DAMPING = 0.5f
    }
}
