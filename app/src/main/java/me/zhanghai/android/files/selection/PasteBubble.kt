/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.selection

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import com.example.liquidglass.LiquidGlassView
import me.zhanghai.android.files.R
import me.zhanghai.android.files.adaptive.GlassStyle
import me.zhanghai.android.files.util.getColorByAttr
import me.zhanghai.android.files.util.getDrawableByAttr
import kotlin.math.min

/**
 * A small glass capsule where the add button sits, shown while files wait to be pasted: cancel,
 * new folder, paste.
 */
class PasteBubble(
    parent: FrameLayout,
    backdrop: View,
    onCancel: () -> Unit,
    onNewFolder: () -> Unit,
    onPaste: () -> Unit
) {
    private val context = parent.context

    private val density = context.resources.displayMetrics.density

    private val row = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        val padding = dp(4)
        setPadding(padding, padding, padding, padding)
    }

    private val cancelButton = newIconButton(
        R.drawable.close_icon_control_normal_24dp, context.getString(android.R.string.cancel),
        onCancel
    )

    private val newFolderButton = newIconButton(
        R.drawable.lf_new_folder_24dp,
        context.getString(R.string.file_list_action_create_directory), onNewFolder
    )

    private val pasteButton = TextView(context).apply {
        gravity = Gravity.CENTER
        maxLines = 1
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        val primary = context.getColorByAttr(androidx.appcompat.R.attr.colorPrimary)
        setTextColor(
            if (ColorUtils.calculateLuminance(primary) > 0.5) Color.BLACK else Color.WHITE
        )
        val scaled = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP, 15f, resources.displayMetrics
        )
        setTextSize(TypedValue.COMPLEX_UNIT_PX, min(scaled, 20 * density))
        setPadding(dp(20), 0, dp(20), 0)
        background = RippleDrawable(
            ColorStateList.valueOf(0x33FFFFFF),
            GradientDrawable().apply {
                cornerRadius = dp(24).toFloat()
                setColor(primary)
            }, null
        )
        setOnClickListener { onPaste() }
    }

    private val view = LiquidGlassView(context).apply {
        id = R.id.paste_bubble
        cornerRadius = dp(28).toFloat()
        GlassStyle.applyNav(this, backdrop)
        bevelWidth = 14 * density
        refractionHeight = 18 * density
        GlassStyle.lift(this)
        GlassStyle.applyLightBubble(this, dp(28).toFloat())
        addView(row, FrameLayout.LayoutParams(-2, -1))
        visibility = View.GONE
    }

    var isShown = false
        private set

    init {
        row.addView(cancelButton, LinearLayout.LayoutParams(dp(48), dp(48)))
        row.addView(newFolderButton, LinearLayout.LayoutParams(dp(48), dp(48)))
        row.addView(pasteButton, LinearLayout.LayoutParams(-2, dp(48)))
        val margin = dp(16)
        parent.addView(
            view,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(56), Gravity.BOTTOM or Gravity.END
            ).apply { setMargins(margin, margin, margin, margin) }
        )
    }

    fun show(label: CharSequence, canPaste: Boolean) {
        val color = GlassStyle.glyphColor(view)
        (cancelButton as ImageView).setColorFilter(color)
        (newFolderButton as ImageView).setColorFilter(color)
        pasteButton.text = label
        for (button in listOf(pasteButton, newFolderButton)) {
            button.isEnabled = canPaste
            button.alpha = if (canPaste) 1f else 0.4f
        }
        if (isShown) {
            return
        }
        isShown = true
        view.animate().cancel()
        view.visibility = View.VISIBLE
        view.alpha = 0f
        view.scaleX = START_SCALE
        view.scaleY = START_SCALE
        // Grows out of the corner the add button occupied.
        view.post {
            view.pivotX = if (view.layoutDirection == View.LAYOUT_DIRECTION_RTL) {
                0f
            } else {
                view.width.toFloat()
            }
            view.pivotY = view.height.toFloat()
            view.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setInterpolator(OvershootInterpolator(1.6f))
                .setDuration(300)
                .start()
        }
    }

    fun hide() {
        if (!isShown) {
            return
        }
        isShown = false
        view.animate().cancel()
        view.animate()
            .alpha(0f)
            .scaleX(START_SCALE)
            .scaleY(START_SCALE)
            .setDuration(140)
            .withEndAction { view.visibility = View.GONE }
            .start()
    }

    private fun newIconButton(
        iconRes: Int,
        description: CharSequence,
        onClick: () -> Unit
    ): View = ImageView(context).apply {
        setImageResource(iconRes)
        scaleType = ImageView.ScaleType.CENTER
        contentDescription = description
        isFocusable = true
        background = context.getDrawableByAttr(
            androidx.appcompat.R.attr.selectableItemBackgroundBorderless
        )
        setOnClickListener { onClick() }
    }

    private fun dp(value: Int): Int = (value * density).toInt()

    private companion object {
        const val START_SCALE = 0.6f
    }
}
