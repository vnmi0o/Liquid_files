/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.view.View
import androidx.appcompat.widget.Toolbar
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import com.google.android.material.appbar.AppBarLayout
import me.zhanghai.android.files.R
import me.zhanghai.android.files.ui.GlassBubbles
import me.zhanghai.android.files.ui.ToolbarBubbles

/** The show or hide sidebar button of Files, for the other tabs of wide windows. */
object TabSidebarButton {
    fun setUp(fragment: Fragment, toolbar: Toolbar, appBar: AppBarLayout, backdrop: View) {
        val host = fragment.activity as? ShellHost
        if (host == null || !host.hasSidebar) {
            toolbar.isVisible = false
            return
        }
        toolbar.setNavigationIcon(R.drawable.menu_icon_control_normal_24dp)
        toolbar.setNavigationContentDescription(R.string.shell_toggle_sidebar)
        toolbar.setNavigationOnClickListener { host.toggleSidebar() }
        toolbar.post {
            ToolbarBubbles.apply(toolbar, true)
            GlassBubbles(toolbar, appBar, backdrop)
        }
    }
}
