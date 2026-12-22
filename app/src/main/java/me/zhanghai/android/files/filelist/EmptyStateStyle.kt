/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.content.res.ColorStateList
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.core.graphics.ColorUtils
import androidx.core.widget.TextViewCompat
import com.google.android.material.R as MaterialR
import com.google.android.material.color.MaterialColors
import me.zhanghai.android.files.R

object EmptyStateStyle {
    private const val VARIANT_ALPHA = 0.6f
    private const val ICON_SIZE_DP = 96

    @StringRes
    fun textRes(isSearching: Boolean): Int =
        if (isSearching) R.string.file_list_no_results else R.string.file_list_empty

    fun apply(view: TextView, isSearching: Boolean) {
        view.setText(textRes(isSearching))
        val onSurface = MaterialColors.getColor(view, MaterialR.attr.colorOnSurface)
        val variant = ColorUtils.setAlphaComponent(onSurface, (VARIANT_ALPHA * 255).toInt())
        view.setTextColor(variant)
        // While searching the keyboard leaves no room for the big icon.
        val iconSize = if (isSearching) 0 else ICON_SIZE_DP
        val size = (iconSize * view.resources.displayMetrics.density).toInt()
        val top = TextViewCompat.getCompoundDrawablesRelative(view)[1]?.mutate()
        top?.setBounds(0, 0, size, size)
        TextViewCompat.setCompoundDrawablesRelative(view, null, top, null, null)
        TextViewCompat.setCompoundDrawableTintList(view, ColorStateList.valueOf(variant))
    }
}
