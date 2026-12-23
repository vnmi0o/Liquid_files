/*
 * Copyright (c) 2021 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import android.content.Context
import android.content.res.ColorStateList
import android.text.TextUtils
import android.util.AttributeSet
import android.widget.TextView
import androidx.annotation.AttrRes
import androidx.appcompat.widget.Toolbar
import androidx.core.widget.TextViewCompat
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.shape.MaterialShapeDrawable

class OverlayToolbar : MaterialToolbar {
    constructor(context: Context) : super(context)

    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs)

    constructor(context: Context, attrs: AttributeSet?, @AttrRes defStyleAttr: Int) : super(
        context, attrs, defStyleAttr
    )

    private var hasTitleView = false

    override fun setTitle(title: CharSequence?) {
        if (!hasTitleView && !title.isNullOrEmpty()) {
            hasTitleView = true
            useRollingTitle()
        }
        super.setTitle(title)
    }

    /** Puts a title view that rolls its numbers where the toolbar would create a plain one. */
    private fun useRollingTitle() {
        try {
            val viewField = Toolbar::class.java.getDeclaredField("mTitleTextView")
                .apply { isAccessible = true }
            if (viewField.get(this) != null) {
                return
            }
            val appearance = Toolbar::class.java.getDeclaredField("mTitleTextAppearance")
                .apply { isAccessible = true }
                .getInt(this)
            val color = Toolbar::class.java.getDeclaredField("mTitleTextColor")
                .apply { isAccessible = true }
                .get(this) as ColorStateList?
            val view: TextView = RollingTextView(context)
            view.setSingleLine()
            view.ellipsize = TextUtils.TruncateAt.END
            if (appearance != 0) {
                TextViewCompat.setTextAppearance(view, appearance)
            }
            color?.let { view.setTextColor(it) }
            viewField.set(this, view)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()

        // @see MaterialShapeUtils.setParentAbsoluteElevation
        val background = background
        if (background is MaterialShapeDrawable && background.isElevationOverlayEnabled) {
            // This fix is needed for elevation overlay after activity recreation on S+.
            background.parentAbsoluteElevation = 0f
        }
    }
}
