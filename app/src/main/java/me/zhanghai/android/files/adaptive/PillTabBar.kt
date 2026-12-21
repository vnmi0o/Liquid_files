/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.IdRes
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.widget.TextViewCompat
import com.google.android.material.color.MaterialColors
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.RelativeCornerSize
import com.google.android.material.shape.ShapeAppearanceModel
import me.zhanghai.android.files.R

/**
 * A floating, capsule-shaped tab bar. Opaque for now; the glass material is applied in a later
 * phase.
 */
class PillTabBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr), ShellPill {
    class Tab(@IdRes val id: Int, @DrawableRes val icon: Int, @StringRes val label: Int)

    override val view: View
        get() = this

    /** Return true to make the clicked tab the selected one. */
    override var onTabClickListener: ((Tab) -> Boolean)? = null

    @IdRes
    override var selectedTabId: Int = View.NO_ID
        set(value) {
            field = value
            for ((tab, view) in tabViews) {
                view.isSelected = tab.id == value
            }
        }

    private val tabViews = mutableListOf<Pair<Tab, TextView>>()
    private val maxBarWidth = resources.getDimensionPixelSize(R.dimen.pill_max_width)

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER
        minimumHeight = resources.getDimensionPixelSize(R.dimen.pill_height)
        val padding = (6 * resources.displayMetrics.density).toInt()
        setPadding(padding, padding, padding, padding)
        val elevationPx = 8 * resources.displayMetrics.density
        background = MaterialShapeDrawable(
            ShapeAppearanceModel.builder().setAllCornerSizes(RelativeCornerSize(0.5f)).build()
        ).apply {
            initializeElevationOverlay(context)
            fillColor = ColorStateList.valueOf(
                MaterialColors.getColor(
                    this@PillTabBar, com.google.android.material.R.attr.colorSurface
                )
            )
            elevation = elevationPx
            setShadowColor(0x66000000)
            shadowCompatibilityMode = MaterialShapeDrawable.SHADOW_COMPAT_MODE_ALWAYS
        }
        elevation = elevationPx
        clipChildren = false
        clipToPadding = false
    }

    override fun setTabs(tabs: List<Tab>) {
        removeAllViews()
        tabViews.clear()
        for (tab in tabs) {
            val view = createTabView(tab)
            addView(view, LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
            tabViews += tab to view
        }
        selectedTabId = selectedTabId
    }

    private fun createTabView(tab: Tab): TextView {
        val density = resources.displayMetrics.density
        val primary = MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary)
        val onSurface = MaterialColors.getColor(
            this, com.google.android.material.R.attr.colorOnSurface
        )
        val tint = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_selected), intArrayOf()),
            intArrayOf(primary, ColorUtils.setAlphaComponent(onSurface, 0xB3))
        )
        return TextView(context).apply {
            id = tab.id
            setText(tab.label)
            // All labels bold, as chosen in the pill comparison.
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            maxLines = 1
            minimumHeight = (48 * density).toInt()
            setPadding((4 * density).toInt(), (6 * density).toInt(), (4 * density).toInt(),
                (6 * density).toInt())
            setTextColor(tint)
            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                this, 6, 11, 1, TypedValue.COMPLEX_UNIT_SP
            )
            compoundDrawablePadding = (2 * density).toInt()
            val icon = ContextCompat.getDrawable(context, tab.icon)!!.mutate()
            setCompoundDrawablesRelativeWithIntrinsicBounds(null, icon, null, null)
            TextViewCompat.setCompoundDrawableTintList(this, tint)
            val indicator = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                // Larger than half the height, so the indicator is fully rounded.
                cornerRadius = 1000f
                setColor(ColorUtils.setAlphaComponent(primary, 0x29))
            }
            val states = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_selected), indicator)
                addState(intArrayOf(), GradientDrawable().apply { alpha = 0 })
            }
            val rippleMask = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 1000f
                setColor(0xFF000000.toInt())
            }
            background = RippleDrawable(
                ColorStateList.valueOf(ColorUtils.setAlphaComponent(onSurface, 0x1F)), states,
                rippleMask
            )
            isClickable = true
            isFocusable = true
            setOnClickListener {
                if (onTabClickListener?.invoke(tab) == true) {
                    selectedTabId = tab.id
                }
            }
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val size = MeasureSpec.getSize(widthMeasureSpec)
        val spec = if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY) {
            MeasureSpec.makeMeasureSpec(size.coerceAtMost(maxBarWidth), MeasureSpec.EXACTLY)
        } else {
            widthMeasureSpec
        }
        super.onMeasure(spec, heightMeasureSpec)
    }
}
