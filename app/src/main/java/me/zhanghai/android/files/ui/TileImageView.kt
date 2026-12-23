/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import android.content.Context
import android.graphics.Outline
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.View
import android.view.ViewOutlineProvider
import androidx.appcompat.widget.AppCompatImageView
import me.zhanghai.android.files.R
import me.zhanghai.android.files.util.getFloatByAttr
import kotlin.math.roundToInt

/**
 * An image in a file's row or tile, whose size never depends on the picture. A
 * [DisabledAlphaImageView] draws through a GPU layer of its own to round its corners, and lays the
 * whole list out again for each picture that arrives; with a hundred tiles both are felt.
 */
class TileImageView(context: Context, attrs: AttributeSet?) : AppCompatImageView(context, attrs) {
    private var isSettingDrawable = false

    init {
        val attributes = context.obtainStyledAttributes(attrs, R.styleable.TileImageView)
        val radius = attributes.getDimension(R.styleable.TileImageView_tileCornerRadius, 0f)
        attributes.recycle()
        if (radius > 0) {
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, radius)
                }
            }
            clipToOutline = true
        }
    }

    override fun setImageDrawable(drawable: Drawable?) {
        isSettingDrawable = true
        super.setImageDrawable(drawable)
        isSettingDrawable = false
    }

    override fun requestLayout() {
        if (!isSettingDrawable) {
            super.requestLayout()
        }
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()

        val isEnabled = android.R.attr.state_enabled in drawableState
        imageAlpha = if (isEnabled) {
            0xFF
        } else {
            (context.getFloatByAttr(android.R.attr.disabledAlpha) * 0xFF).roundToInt()
        }
    }
}
