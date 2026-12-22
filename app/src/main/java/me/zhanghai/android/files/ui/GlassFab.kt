/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import androidx.core.graphics.ColorUtils
import com.example.liquidglass.LiquidGlassView
import com.leinardi.android.speeddial.SpeedDialView
import me.zhanghai.android.files.adaptive.DebugFlags
import me.zhanghai.android.files.adaptive.GlassStyle
import me.zhanghai.android.files.util.getColorByAttr

/**
 * Turns the speed dial's main button into a glass circle tinted with the theme colour, and makes
 * a tap call [onClick] (which opens a [GlassMenu]) instead of fanning out the speed dial.
 */
object GlassFab {
    private const val FILL_ALPHA = 0xB3

    fun install(speedDial: SpeedDialView, backdrop: View, onClick: (View) -> Unit) {
        val fab = speedDial.mainFab
        // Replaces the speed dial's own listener, so it never opens.
        fab.setOnClickListener { onClick(it) }
        GlassMenu.enablePressAndSlide(fab)
        val parent = speedDial.parent as? FrameLayout ?: return
        if (DebugFlags.on("opaquebubbles")) {
            return
        }
        val context = speedDial.context
        val primary = context.getColorByAttr(androidx.appcompat.R.attr.colorPrimary)
        // A pale theme colour (the monochrome one) needs a dark plus to stay visible.
        val iconColor =
            if (ColorUtils.calculateLuminance(primary) > 0.5) Color.BLACK else Color.WHITE
        speedDial.mainFabClosedBackgroundColor = Color.TRANSPARENT
        speedDial.mainFabOpenedBackgroundColor = Color.TRANSPARENT
        speedDial.mainFabClosedIconColor = iconColor
        speedDial.mainFabOpenedIconColor = iconColor
        fab.backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
        fab.imageTintList = ColorStateList.valueOf(iconColor)
        fab.compatElevation = 0f
        fab.compatPressedTranslationZ = 0f
        fab.compatHoveredFocusedTranslationZ = 0f

        val glass = LiquidGlassView(context).apply {
            id = me.zhanghai.android.files.R.id.glass_fab_glass
            GlassStyle.applyNav(this, backdrop)
            val density = resources.displayMetrics.density
            bevelWidth = 14 * density
            refractionHeight = 18 * density
            setGlassTint(primary, 0.96f)
            // The library only tints glass faintly; this keeps the theme colour bright.
            addView(
                View(context).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        // The bright rim the toolbar buttons and menus have.
                        setStroke(
                            density.toInt().coerceAtLeast(1),
                            if (GlassStyle.isNight(speedDial)) 0x40FFFFFF else 0x80FFFFFF.toInt()
                        )
                        setColor(
                            if (GlassStyle.isEnabled) {
                                ColorUtils.setAlphaComponent(primary, FILL_ALPHA)
                            } else {
                                primary
                            }
                        )
                    }
                },
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
            enablePressEffect = false
            isClickable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            GlassStyle.lift(this)
            visibility = View.GONE
        }
        parent.addView(
            glass, parent.indexOfChild(speedDial),
            FrameLayout.LayoutParams(0, 0, Gravity.LEFT or Gravity.TOP)
        )
        // The glass is lifted for its shadow; keep the button's icon drawn above it.
        speedDial.translationZ = glass.elevation + speedDial.resources.displayMetrics.density

        val dialLocation = IntArray(2)
        val parentLocation = IntArray(2)
        // Follow the button, including its own show and hide animations.
        val sync = ViewTreeObserver.OnPreDrawListener {
            val shown = fab.isShown && fab.width > 0
            if (!shown) {
                if (glass.visibility != View.GONE) {
                    glass.visibility = View.GONE
                }
                return@OnPreDrawListener true
            }
            val lp = glass.layoutParams
            if (lp.width != fab.width || lp.height != fab.height) {
                lp.width = fab.width
                lp.height = fab.height
                glass.layoutParams = lp
                glass.cornerRadius = fab.height / 2f
            }
            speedDial.getLocationInWindow(dialLocation)
            parent.getLocationInWindow(parentLocation)
            glass.translationX =
                (dialLocation[0] - parentLocation[0] + fab.left + fab.translationX - glass.left)
            glass.translationY =
                (dialLocation[1] - parentLocation[1] + fab.top + fab.translationY - glass.top)
            glass.scaleX = fab.scaleX
            glass.scaleY = fab.scaleY
            glass.alpha = fab.alpha * speedDial.alpha
            if (glass.visibility != View.VISIBLE) {
                glass.visibility = View.VISIBLE
            }
            true
        }
        val attach = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                v.viewTreeObserver.addOnPreDrawListener(sync)
            }

            override fun onViewDetachedFromWindow(v: View) {
                v.viewTreeObserver.removeOnPreDrawListener(sync)
            }
        }
        fab.addOnAttachStateChangeListener(attach)
        if (fab.isAttachedToWindow) {
            attach.onViewAttachedToWindow(fab)
        }
    }
}
