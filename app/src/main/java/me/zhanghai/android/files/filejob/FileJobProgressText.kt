/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filejob

import java.text.NumberFormat
import java.util.Locale
import kotlin.math.min

object FileJobProgressText {
    /** Rounds down, so that 100 means everything is done. */
    fun percent(fraction: Float): Int =
        if (fraction >= 1f) 100 else min((fraction * 100 + 0.001f).toInt(), 99).coerceAtLeast(0)

    /** The percentage, when there is one, in front of what the job says about itself. */
    fun detail(fraction: Float?, detail: CharSequence?, locale: Locale): String {
        val percent = fraction?.let {
            NumberFormat.getPercentInstance(locale).format(percent(it) / 100.0)
        }
        return listOfNotNull(percent, detail?.toString()?.ifEmpty { null }).joinToString(" · ")
    }
}
