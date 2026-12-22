/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.selection.SelectionBar

/**
 * Implemented by the activity that owns the adaptive navigation shell (bottom pill on compact
 * windows, sidebar on wider ones), so that screens hosted inside it can cooperate with it.
 */
interface ShellHost {
    /** Whether the window is wide enough to show a sidebar (and the sidebar is available). */
    val hasSidebar: Boolean

    /** Shows or hides the sidebar. No-op when [hasSidebar] is false. */
    fun toggleSidebar()

    /**
     * Shows or hides the bottom pill, for screens that need the bottom edge (for example the
     * paste bar). No-op when there is no pill.
     */
    fun setPillVisible(visible: Boolean)

    /** The search field takes over the top bar, so the bottom pill steps aside while it is open. */
    fun setSearchActive(active: Boolean)

    /** Puts the selection's actions where the dock is; the dock steps aside meanwhile. */
    fun showSelectionBar(actions: List<SelectionBar.Action>, onClick: (android.view.View, Int) -> Unit)

    fun hideSelectionBar()

    /** Brings the collapsed pill back, for example after navigating to another folder. */
    fun expandDock()

    /** Opens [file] with the viewer the Files screen would use. */
    fun openFile(file: FileItem)

    /** Whether [returnToPreviousTab] has a tab to go back to. */
    val returnsToPreviousTab: Boolean

    /** Goes back to the tab a folder was opened from; false when there is none. */
    fun returnToPreviousTab(): Boolean

    /** Tells the shell the Files screen now shows [path]. */
    fun onFilesPathChanged(path: java8.nio.file.Path)
}
