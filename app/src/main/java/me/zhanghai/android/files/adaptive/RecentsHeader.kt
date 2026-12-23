/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import com.google.android.material.appbar.AppBarLayout
import me.zhanghai.android.files.R
import me.zhanghai.android.files.ui.CollapseMath

/** The All / Folders / Files switch and the app chips, which fold away with the large title. */
class RecentsHeader(
    inflater: LayoutInflater,
    titleBlock: ViewGroup,
    appBarLayout: AppBarLayout,
    onMode: (RecentsMode) -> Unit,
    onSource: (String?) -> Unit
) {
    private val view = inflater.inflate(R.layout.recents_header, titleBlock, false)
    private val modes = view.findViewById<SlidingSelectionLayout>(R.id.recentsModes)
    private val sourceScroller = view.findViewById<View>(R.id.recentsSources)
    private val sourceList = view.findViewById<SlidingSelectionLayout>(R.id.recentsSourceList)

    private var shownChoices = emptyList<RecentSource>()

    init {
        val context = view.context
        modes.setColors(
            ContextCompat.getColor(context, R.color.lf_segment_thumb),
            ContextCompat.getColor(context, R.color.lf_segment_track)
        )
        modes.maxWidth =
            context.resources.getDimensionPixelSize(R.dimen.lf_recents_segments_max_width)
        modes.listenToChoices()
        // In the order of the segments.
        modes.onSelect = { onMode(RecentsMode.values()[it]) }
        sourceList.setColors(ContextCompat.getColor(context, R.color.ios_fill))
        // The first chip is every app.
        sourceList.onSelect = { onSource(shownChoices.getOrNull(it - 1)?.key) }
        titleBlock.addView(view)
        appBarLayout.addOnOffsetChangedListener { layout, offset ->
            view.alpha = CollapseMath.breadcrumbAlpha(
                CollapseMath.collapsedFraction(offset, layout.totalScrollRange)
            )
        }
    }

    fun bind(state: RecentsState) {
        modes.select(state.mode.ordinal)
        val choices = state.sources.choices
        sourceScroller.isVisible = choices.isNotEmpty()
        // Hidden chips are kept, so that they are still in place when they come back.
        if (choices.isEmpty()) {
            return
        }
        if (choices != shownChoices) {
            showChips(choices)
        }
        sourceList.select(choices.indexOfFirst { it.key == state.sources.selected } + 1)
    }

    private fun showChips(choices: List<RecentSource>) {
        shownChoices = choices
        sourceList.reset()
        sourceList.removeAllViews()
        val inflater = LayoutInflater.from(sourceList.context)
        for (source in listOf<RecentSource?>(null) + choices) {
            val chip = inflater.inflate(R.layout.recents_source_chip, sourceList, false) as TextView
            chip.text = source?.label ?: sourceList.context.getString(R.string.recents_source_all)
            sourceList.addView(chip)
        }
        sourceList.listenToChoices()
    }
}
