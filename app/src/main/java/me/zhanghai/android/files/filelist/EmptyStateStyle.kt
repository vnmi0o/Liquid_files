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

    @StringRes
    fun textRes(isSearching: Boolean): Int =
        if (isSearching) R.string.file_list_no_results else R.string.file_list_empty

    fun apply(view: TextView, isSearching: Boolean) {
        view.setText(textRes(isSearching))
        val onSurface = MaterialColors.getColor(view, MaterialR.attr.colorOnSurface)
        val variant = ColorUtils.setAlphaComponent(onSurface, (VARIANT_ALPHA * 255).toInt())
        view.setTextColor(variant)
        TextViewCompat.setCompoundDrawableTintList(view, ColorStateList.valueOf(variant))
    }
}
