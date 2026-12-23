/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import me.zhanghai.android.files.R
import me.zhanghai.android.files.adaptive.SlidingSelectionLayout

/** The Everywhere / This folder switch under the title of Files while it searches. */
class SearchScopeSwitch(
    inflater: LayoutInflater,
    titleBlock: ViewGroup,
    onChange: (folderOnly: Boolean) -> Unit
) {
    private val view = inflater.inflate(R.layout.search_scope, titleBlock, false)
        as SlidingSelectionLayout

    init {
        val context = view.context
        view.setColors(
            ContextCompat.getColor(context, R.color.lf_segment_thumb),
            ContextCompat.getColor(context, R.color.lf_segment_track)
        )
        view.maxWidth =
            context.resources.getDimensionPixelSize(R.dimen.lf_recents_segments_max_width)
        view.listenToChoices()
        view.onSelect = { onChange(it == 1) }
        view.isVisible = false
        titleBlock.addView(view)
    }

    fun bind(visible: Boolean, folderOnly: Boolean) {
        view.isVisible = visible
        view.select(if (folderOnly) 1 else 0)
    }
}
