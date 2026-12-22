/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.selection

import android.content.Context
import android.graphics.drawable.Drawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.example.liquidglass.LiquidGlassView
import me.zhanghai.android.files.R
import me.zhanghai.android.files.adaptive.GlassStyle
import me.zhanghai.android.files.ui.GlassMenu
import me.zhanghai.android.files.util.getDrawableByAttr
import kotlin.math.min

/**
 * The glass bar of actions on the current selection. It takes the dock's place: same size, same
 * glass, so entering selection reads as the dock changing what it holds.
 */
class SelectionBar(context: Context, backdrop: View) {
    class Action(
        val id: Int,
        val label: CharSequence,
        val icon: Drawable,
        val enabled: Boolean
    )

    private val density = context.resources.displayMetrics.density

    private val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }

    val view: LiquidGlassView = LiquidGlassView(context).apply {
        id = R.id.selection_bar
        cornerRadius = context.resources.getDimensionPixelSize(R.dimen.pill_height) / 2f
        GlassStyle.applyNav(this, backdrop)
        GlassStyle.lift(this)
        GlassStyle.applyLightBubble(
            this, context.resources.getDimensionPixelSize(R.dimen.pill_height) / 2f
        )
        addView(
            row,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        visibility = View.GONE
    }

    private var actionIds = emptyList<Int>()

    private var isShowing = false

    /** Shows [actions]; the buttons are only rebuilt when the set of actions changes. */
    fun bind(actions: List<Action>, onClick: (View, Int) -> Unit) {
        if (actionIds != actions.map { it.id }) {
            actionIds = actions.map { it.id }
            row.removeAllViews()
            repeat(actions.size) { row.addView(newButton(), LinearLayout.LayoutParams(0, -1, 1f)) }
        }
        actions.forEachIndexed { index, action ->
            val button = row.getChildAt(index) as LinearLayout
            val color = GlassStyle.glyphColor(view)
            val icon = button.getChildAt(0) as ImageView
            icon.setImageDrawable(action.icon.mutate().apply { setTint(color) })
            val label = button.getChildAt(1) as TextView
            label.text = action.label
            label.setTextColor(color)
            button.contentDescription = action.label
            button.isEnabled = action.enabled
            button.alpha = if (action.enabled) 1f else DISABLED_ALPHA
            button.setOnClickListener { onClick(it, action.id) }
            GlassMenu.enablePressAndSlide(button) { action.id == R.id.lf_action_more }
        }
    }

    fun show() {
        // Selecting more while the bar is still animating in must not restart the animation.
        if (isShowing) {
            return
        }
        isShowing = true
        view.animate().cancel()
        view.visibility = View.VISIBLE
        view.alpha = 0f
        view.scaleX = START_SCALE
        view.scaleY = START_SCALE
        view.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setInterpolator(OvershootInterpolator(2f))
            .setDuration(SHOW_MS)
            .start()
    }

    fun hide() {
        isShowing = false
        if (view.visibility != View.VISIBLE) {
            return
        }
        view.animate().cancel()
        view.animate()
            .alpha(0f)
            .scaleX(START_SCALE)
            .scaleY(START_SCALE)
            .setDuration(HIDE_MS)
            .withEndAction { view.visibility = View.GONE }
            .start()
    }

    private fun newButton(): LinearLayout {
        val context = row.context
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isFocusable = true
            background = context.getDrawableByAttr(
                androidx.appcompat.R.attr.selectableItemBackgroundBorderless
            )
            val size = (ICON_DP * density).toInt()
            addView(ImageView(context), LinearLayout.LayoutParams(size, size))
            addView(
                TextView(context).apply {
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    gravity = Gravity.CENTER
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                    // Follows the font setting, up to what the bar's height can hold.
                    val scaled = TypedValue.applyDimension(
                        TypedValue.COMPLEX_UNIT_SP, LABEL_SP, resources.displayMetrics
                    )
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, min(scaled, MAX_LABEL_DP * density))
                },
                LinearLayout.LayoutParams(-1, -2)
            )
        }
    }

    private companion object {
        const val ICON_DP = 24
        const val LABEL_SP = 11f
        const val MAX_LABEL_DP = 15f
        const val DISABLED_ALPHA = 0.35f
        const val START_SCALE = 0.92f
        const val SHOW_MS = 280L
        const val HIDE_MS = 140L
    }
}
