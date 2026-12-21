/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import me.zhanghai.android.files.file.FileItem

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

    /** Opens [file] with the viewer the Files screen would use. */
    fun openFile(file: FileItem)
}
