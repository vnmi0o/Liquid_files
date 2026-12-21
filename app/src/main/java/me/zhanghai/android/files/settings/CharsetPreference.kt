/*
 * Copyright (c) 2018 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.settings

import android.content.Context
import android.util.AttributeSet
import androidx.annotation.AttrRes
import androidx.annotation.StyleRes
import androidx.preference.ListPreference
import androidx.preference.Preference.SummaryProvider
import java.nio.charset.Charset

class CharsetPreference : ListPreference {
    constructor(context: Context) : super(context)

    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs)

    constructor(context: Context, attrs: AttributeSet?, @AttrRes defStyleAttr: Int) : super(
        context, attrs, defStyleAttr
    )

    constructor(
        context: Context,
        attrs: AttributeSet?,
        @AttrRes defStyleAttr: Int,
        @StyleRes defStyleRes: Int
    ) : super(context, attrs, defStyleAttr, defStyleRes)

    init {
        summaryProvider = SummaryProvider<CharsetPreference> { preference ->
            preference.value?.let { runCatching { Charset.forName(it).displayName() }.getOrDefault(it) }
        }
    }

    // Charset.availableCharsets() is slow, so it must not run while Settings is opening.
    override fun onClick() {
        if (entries == null) {
            val charsets = Charset.availableCharsets()
            entries = charsets.values.map { it.displayName() }.toTypedArray<CharSequence>()
            entryValues = charsets.keys.toTypedArray<CharSequence>()
        }
        super.onClick()
    }
}
