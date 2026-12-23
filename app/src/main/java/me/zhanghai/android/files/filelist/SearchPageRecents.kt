/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import me.zhanghai.android.files.R

/** The recent searches the search page offers while nothing is typed. */
class SearchPageRecents(
    container: ViewGroup,
    private val list: View,
    private val onPick: (String) -> Unit,
    private val onCleared: () -> Unit
) {
    private val inflater = LayoutInflater.from(container.context)
    private val panel = inflater.inflate(R.layout.lf_search_recents, container, false)
    private val rows = panel.findViewById<ViewGroup>(R.id.lfRecentSearchesList)

    init {
        panel.findViewById<View>(R.id.lfRecentSearchesClear).setOnClickListener {
            RecentSearches.clear(it.context)
            onCleared()
        }
        // Last, so that it is above the empty list and gets the touches.
        container.addView(panel)
        // The list pads itself to start below the toolbar; start where it does.
        list.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (panel.paddingTop != list.paddingTop) {
                panel.post { panel.updatePadding(top = list.paddingTop) }
            }
        }
    }

    /** Shows the panel if [wanted] and there is something in it; returns whether it shows. */
    fun show(wanted: Boolean): Boolean {
        val queries = if (wanted) RecentSearches.entries(panel.context) else emptyList()
        panel.isVisible = queries.isNotEmpty()
        if (queries.isEmpty()) {
            return false
        }
        panel.updatePadding(top = list.paddingTop)
        rows.removeAllViews()
        for (query in queries) {
            val row = inflater.inflate(R.layout.lf_search_recent_item, rows, false) as TextView
            row.text = query
            row.setOnClickListener { onPick(query) }
            rows.addView(row)
        }
        return true
    }
}
