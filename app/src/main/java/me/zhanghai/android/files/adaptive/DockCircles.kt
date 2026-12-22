/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.animation.TimeAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.appcompat.content.res.AppCompatResources
import com.example.liquidglass.GlassAccessibility
import com.example.liquidglass.LiquidGlassView
import me.zhanghai.android.files.R

/**
 * What the collapsed dock looks like: the circle with the selected tab, and a search circle
 * beside it. Both are drawn by one glass view with two shapes, so the second circle does not
 * capture the screen a second time. Where the library cannot do that (below Android 13, or with
 * Liquid Glass off) the search circle is a plain filled one that never samples the screen.
 */
class DockCircles(
    private val root: ViewGroup,
    backdrop: View,
    private val size: Int,
    margin: Int,
    onExpand: () -> Unit,
    onSearch: () -> Unit
) {
    private val context: Context = root.context
    private val density = context.resources.displayMetrics.density
    private val gap = (GAP_DP * density).toInt()
    // Room for the shapes to swell inside the glass view.
    private val pad = (PAD_DP * density).toInt()
    private val twoShapes = GlassStyle.isEnabled &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        // The library then fills the whole view instead of its shapes.
        !GlassAccessibility.prefersReducedTransparency(context)

    val icon = createIcon()
    private val searchIcon = createIcon().apply {
        setImageDrawable(
            AppCompatResources.getDrawable(context, R.drawable.search_icon_control_normal_24dp)
                ?.mutate()
        )
    }

    val circle = createButton(icon, R.string.shell_dock_expand, onExpand)
    val search = createButton(searchIcon, R.string.search, onSearch)

    // The library's view swallows every touch; between and around the circles they are the list's.
    @SuppressLint("ClickableViewAccessibility")
    private val glass = object : LiquidGlassView(context) {
        override fun onTouchEvent(event: MotionEvent): Boolean = false
    }.apply {
        cornerRadius = size / 2f
        GlassStyle.applyNav(this, backdrop)
        enablePressEffect = false
        isClickable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private val views = ArrayList<View>()
    private val shape = RectF()

    private val circlePress = Spring(PRESS_STIFFNESS, PRESS_DAMPING)
    private val searchPress = Spring(PRESS_STIFFNESS, PRESS_DAMPING)
    private val pressAnimator = TimeAnimator().apply {
        setTimeListener { animation, _, delta ->
            circlePress.step(delta / 1000f)
            searchPress.step(delta / 1000f)
            if (circlePress.isSettled(0.002f) && searchPress.isSettled(0.002f)) {
                circlePress.snapTo(circlePress.target)
                searchPress.snapTo(searchPress.target)
                animation.cancel()
            }
            applyPress()
        }
    }

    init {
        val searchStart = margin + size + gap
        if (twoShapes) {
            // Shadows come from plain views: one outline cannot follow two circles.
            add(createShadow(), size, size, margin, 0f)
            add(createShadow(), size, size, searchStart, 0f)
            glass.outlineProvider = null
            glass.elevation = ELEVATION_DP * density
            add(glass, 2 * size + gap + 2 * pad, size + 2 * pad, margin - pad, 0f)
        } else {
            GlassStyle.lift(glass)
            add(glass, size, size, margin, 0f)
            search.background = GlassStyle.solidCapsule(search)
            add(createShadow(), size, size, searchStart, 0f)
        }
        add(circle, size, size, margin, BUTTON_ELEVATION_DP * density)
        add(search, size, size, searchStart, BUTTON_ELEVATION_DP * density)
        if (twoShapes) {
            // The last view laid out, so the others are in place too.
            search.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> applyPress() }
        }
        glass.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}

            override fun onViewDetachedFromWindow(v: View) {
                pressAnimator.cancel()
            }
        })
        setAlpha(0f)
    }

    private fun createIcon() = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        val padding = size / 4
        setPadding(padding, padding, padding, padding)
        setColorFilter(GlassStyle.glyphColor(root))
    }

    private fun createButton(icon: ImageView, label: Int, onClick: () -> Unit) =
        FrameLayout(context).apply {
            addView(icon, FrameLayout.LayoutParams(size, size))
            contentDescription = context.getString(label)
            isFocusable = true
            setOnClickListener { onClick() }
        }

    private fun createShadow() = View(context).apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        // Next to nothing, but a view that draws nothing at all may cast no shadow.
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0x01FFFFFF)
        }
        GlassStyle.lift(this)
    }

    private fun add(view: View, width: Int, height: Int, start: Int, elevation: Float) {
        if (elevation > 0f) {
            view.outlineProvider = null
            view.elevation = elevation
        }
        root.addView(
            view,
            FrameLayout.LayoutParams(width, height, Gravity.BOTTOM or Gravity.START).apply {
                marginStart = start
            }
        )
        views += view
    }

    fun setBottomMargin(bottom: Int) {
        for (view in views) {
            val params = view.layoutParams as ViewGroup.MarginLayoutParams
            val margin = if (twoShapes && view === glass) bottom - pad else bottom
            if (params.bottomMargin != margin) {
                params.bottomMargin = margin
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

    /** Makes [button] swell like a droplet; null lets go of both. */
    fun setPressed(button: View?) {
        val circleTarget = if (button === circle) 1f else 0f
        val searchTarget = if (button === search) 1f else 0f
        if (circlePress.target == circleTarget && searchPress.target == searchTarget) {
            return
        }
        if (LensMotion.animationsEnabled()) {
            circlePress.target = circleTarget
            searchPress.target = searchTarget
            if (!pressAnimator.isStarted) {
                pressAnimator.start()
            }
        } else {
            circlePress.snapTo(circleTarget)
            searchPress.snapTo(searchTarget)
            applyPress()
        }
    }

    private fun applyPress() {
        val circleScale = 1f + PRESS_SWELL * circlePress.value
        val searchScale = 1f + PRESS_SWELL * searchPress.value
        scale(circle, circleScale)
        scale(search, searchScale)
        if (twoShapes) {
            val radius = setShape(circle, circleScale)
            glass.setPrimaryShape(shape, radius)
            val searchRadius = setShape(search, searchScale)
            // No blending at rest: the gap stays clean. [DockMorphView] draws the merge.
            glass.setSecondaryShape(shape, searchRadius, 0f)
        } else {
            scale(glass, circleScale)
        }
    }

    private fun scale(view: View, scale: Float) {
        view.scaleX = scale
        view.scaleY = scale
    }

    /** Puts [button]'s circle, in the glass view's coordinates, in [shape]; returns its radius. */
    private fun setShape(button: View, scale: Float): Float {
        val radius = size / 2f * scale
        val centerX = button.left - glass.left + size / 2f
        val centerY = button.top - glass.top + size / 2f
        shape.set(centerX - radius, centerY - radius, centerX + radius, centerY + radius)
        return radius
    }

    private companion object {
        const val GAP_DP = 10
        const val PAD_DP = 8
        const val ELEVATION_DP = 8.5f
        const val BUTTON_ELEVATION_DP = 9f
        const val PRESS_SWELL = 0.08f
        const val PRESS_STIFFNESS = 380f
        const val PRESS_DAMPING = 0.5f
    }
}
