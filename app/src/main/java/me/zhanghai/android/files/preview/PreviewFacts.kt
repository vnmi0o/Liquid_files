/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.preview

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.widget.TextViewCompat
import me.zhanghai.android.files.R
import me.zhanghai.android.files.compat.getColorCompat
import me.zhanghai.android.files.util.getColorStateListByAttr
import me.zhanghai.android.files.util.getResourceIdByAttr
import kotlin.math.roundToInt

/** Rows of a label and a value with hairlines between them. */
internal object PreviewFacts {
    fun show(layout: LinearLayout, details: List<Pair<Int, String>>) {
        val context = layout.context
        val density = context.resources.displayMetrics.density
        layout.removeAllViews()
        // Side by side, large text would break in the middle of words.
        val isStacked = context.resources.configuration.fontScale > 1.3f
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        details.forEachIndexed { index, (labelRes, value) ->
            if (index > 0) {
                val line = View(context)
                line.setBackgroundColor(context.getColorCompat(R.color.ios_separator))
                val height = (density / 2).roundToInt().coerceAtLeast(1)
                layout.addView(
                    line, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height)
                )
            }
            val row = LinearLayout(context)
            row.orientation = if (isStacked) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            val padding = (10 * density).roundToInt()
            row.setPadding(0, padding, 0, padding)
            val label = newText(context, android.R.attr.textColorSecondary)
            label.setText(labelRes)
            val valueText = newText(context, android.R.attr.textColorPrimary)
            valueText.text = value
            if (isStacked) {
                row.addView(label)
                row.addView(valueText)
            } else {
                row.addView(label, LinearLayout.LayoutParams(0, wrap, 2f))
                valueText.gravity = Gravity.END
                row.addView(
                    valueText,
                    LinearLayout.LayoutParams(0, wrap, 3f).apply { marginStart = padding }
                )
            }
            layout.addView(
                row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, wrap)
            )
        }
    }

    private fun newText(context: Context, colorAttr: Int): TextView {
        val text = TextView(context)
        TextViewCompat.setTextAppearance(
            text,
            context.getResourceIdByAttr(com.google.android.material.R.attr.textAppearanceBody2)
        )
        text.setTextColor(context.getColorStateListByAttr(colorAttr))
        return text
    }
}
