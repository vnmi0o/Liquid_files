/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.openwith

import android.content.Context
import android.util.AttributeSet
import androidx.preference.ListPreference
import androidx.preference.Preference
import me.zhanghai.android.files.R

/** Picks the default app for one kind of file; the key says which kind. */
class DefaultAppPreference(context: Context, attrs: AttributeSet?) :
    ListPreference(context, attrs) {
    init {
        summaryProvider = Preference.SummaryProvider<DefaultAppPreference> { preference ->
            preference.value?.takeIf { it.isNotEmpty() }?.let { DefaultApps.labelOf(it) }
                ?: preference.context.getString(R.string.lf_open_with_system)
        }
    }

    // The apps are looked up only when asked for, so that Settings opens without the wait.
    override fun onClick() {
        val category =
            OpenWithCategory.entries.first { context.getString(it.keyRes) == key }
        val choices = DefaultApps.choices(category)
        entries = (listOf(context.getString(R.string.lf_open_with_system)) +
            choices.map { it.label }).toTypedArray<CharSequence>()
        entryValues = (listOf("") + choices.map { it.packageName }).toTypedArray<CharSequence>()
        super.onClick()
    }
}
