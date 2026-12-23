/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.view.LayoutInflater
import android.view.View
import androidx.appcompat.widget.Toolbar
import androidx.core.view.isVisible
import me.zhanghai.android.files.R

/** Where the back and forward buttons of the Files screen can go. */
object HistoryRules {
    /** Whether system Back has somewhere to go, other than out of the app. */
    fun canGoBack(canNavigateUp: Boolean, isFileView: Boolean, returnsToTab: Boolean): Boolean =
        canNavigateUp || isFileView || returnsToTab

    /** The folder that was come out of, which the breadcrumbs still show; null if there is none. */
    fun <T : Any> forward(paths: List<T>, selectedIndex: Int): T? =
        paths.getOrNull(selectedIndex + 1)
}

/**
 * Back and forward chevrons after the sidebar button of a wide window, where there is no other
 * visible way back. They step aside when the toolbar is too narrow for them.
 */
class HistoryButtons(toolbar: Toolbar, onBack: () -> Unit, onForward: () -> Unit) {
    private val view = LayoutInflater.from(toolbar.context)
        .inflate(R.layout.lf_history_buttons, toolbar, false)
    private val back = view.findViewById<View>(R.id.lfHistoryBack)
    private val forward = view.findViewById<View>(R.id.lfHistoryForward)

    init {
        back.setOnClickListener { onBack() }
        forward.setOnClickListener { onForward() }
        toolbar.addView(view)
        val minWidth =
            toolbar.resources.getDimensionPixelSize(R.dimen.lf_history_min_toolbar_width)
        toolbar.addOnLayoutChangeListener { _, left, _, right, _, _, _, _, _ ->
            val fits = right - left >= minWidth
            if (view.isVisible != fits) {
                toolbar.post { view.isVisible = fits }
            }
        }
    }

    fun update(canGoBack: Boolean, canGoForward: Boolean) {
        setEnabled(back, canGoBack)
        setEnabled(forward, canGoForward)
    }

    private fun setEnabled(button: View, enabled: Boolean) {
        button.isEnabled = enabled
        button.alpha = if (enabled) 1f else DISABLED_ALPHA
    }

    private companion object {
        const val DISABLED_ALPHA = 0.3f
    }
}
