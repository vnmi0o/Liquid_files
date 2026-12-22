/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.ImageButton
import androidx.appcompat.widget.ActionMenuView
import androidx.appcompat.widget.Toolbar
import androidx.core.view.children
import com.example.liquidglass.LiquidGlassView
import com.google.android.material.appbar.AppBarLayout
import me.zhanghai.android.files.adaptive.GlassStyle

/**
 * Glass behind the toolbar's buttons: one capsule under the action buttons and a circle under the
 * navigation button. The glass sits in its own layer below the app bar, so the list scrolling
 * under it is what gets refracted, and the real buttons stay sharp on top.
 */
class GlassBubbles(
    private val toolbar: Toolbar,
    private val appBar: AppBarLayout,
    private val backdrop: View
) {
    private val parent = appBar.parent as ViewGroup
    private val layer = FrameLayout(toolbar.context).apply {
        isClickable = false
        clipChildren = false
    }
    private val capsule = newGlass()
    private val circle = newGlass()
    private val anchorLocation = IntArray(2)
    private val layerLocation = IntArray(2)
    private val height = (BUBBLE_HEIGHT_DP * toolbar.resources.displayMetrics.density).toInt()

    init {
        parent.addView(
            layer, parent.indexOfChild(appBar),
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        layer.addView(capsule)
        layer.addView(circle)
        appBar.addOnOffsetChangedListener { _, _ -> update() }
        // The buttons can change size without the toolbar doing so, for example after search closes.
        val layout = ViewTreeObserver.OnGlobalLayoutListener { update() }
        // Hiding or fading the toolbar lays nothing out, so follow that before each frame.
        var wasShown = false
        val preDraw = ViewTreeObserver.OnPreDrawListener {
            if (toolbar.isShown != wasShown) {
                wasShown = toolbar.isShown
                update()
            }
            if (layer.alpha != toolbar.alpha) {
                layer.alpha = toolbar.alpha
            }
            true
        }
        layer.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                v.viewTreeObserver.addOnGlobalLayoutListener(layout)
                v.viewTreeObserver.addOnPreDrawListener(preDraw)
            }

            override fun onViewDetachedFromWindow(v: View) {
                v.viewTreeObserver.removeOnGlobalLayoutListener(layout)
                v.viewTreeObserver.removeOnPreDrawListener(preDraw)
            }
        })
        if (layer.isAttachedToWindow) {
            layer.viewTreeObserver.addOnGlobalLayoutListener(layout)
            layer.viewTreeObserver.addOnPreDrawListener(preDraw)
        }
        toolbar.post { update() }
    }

    private fun newGlass(): LiquidGlassView =
        LiquidGlassView(toolbar.context).apply {
            GlassStyle.applyNav(this, backdrop)
            val density = resources.displayMetrics.density
            bevelWidth = 14 * density
            refractionHeight = 18 * density
            val night = (resources.configuration.uiMode and
                android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
            // Dark glass under light icons at night, light glass under dark icons by day.
            if (night) setGlassTint(0xFF2C2C2E.toInt(), 0.9f) else setGlassTint(0xFFFFFFFF.toInt(), 0.9f)
            enablePressEffect = false
            GlassStyle.lift(this)
            visibility = View.GONE
        }

    /** Follows the real buttons, which move with the collapsing header. */
    fun update() {
        var actions: View? = null
        var navigation: View? = null
        for (child in toolbar.children) {
            when {
                child is ActionMenuView && child.isShown && child.width > 0 -> actions = child
                child is ImageButton && child.isShown && child.width > 0 -> navigation = child
            }
        }
        place(capsule, actions, circle = false)
        place(circle, navigation, circle = true)
    }

    private fun place(glass: LiquidGlassView, anchor: View?, circle: Boolean) {
        if (anchor == null) {
            glass.visibility = View.GONE
            return
        }
        anchor.getLocationOnScreen(anchorLocation)
        layer.getLocationOnScreen(layerLocation)
        val anchorLeft = anchorLocation[0] - layerLocation[0]
        val anchorTop = anchorLocation[1] - layerLocation[1]
        val width = if (circle) height else anchor.width
        val left = if (circle) anchorLeft + (anchor.width - width) / 2 else anchorLeft
        val top = anchorTop + (anchor.height - height) / 2
        val lp = glass.layoutParams as? FrameLayout.LayoutParams
            ?: FrameLayout.LayoutParams(width, height)
        if (lp.width != width || lp.height != height) {
            lp.width = width
            lp.height = height
            glass.layoutParams = lp
        }
        if (glass.cornerRadius != height / 2f) {
            glass.cornerRadius = height / 2f
        }
        glass.translationX = left.toFloat()
        glass.translationY = top.toFloat()
        glass.visibility = View.VISIBLE
    }

    private companion object {
        const val BUBBLE_HEIGHT_DP = 44
    }
}
