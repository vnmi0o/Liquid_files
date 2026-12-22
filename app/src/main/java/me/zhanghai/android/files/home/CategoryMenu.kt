/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import android.view.Menu
import me.zhanghai.android.files.R
import me.zhanghai.android.files.filelist.FileItemMenu.items

/** Leaves only what makes sense without a current folder in the Files screen's menu. */
object CategoryMenu {
    private val KEPT_IDS = setOf(
        R.id.action_search, R.id.action_view_sort, R.id.action_show_preview, R.id.action_refresh,
        R.id.action_select_all, R.id.action_show_hidden_files
    )

    // There are no folders to put first, and a category always has a view and sorting of its own.
    private val HIDDEN_VIEW_SORT_IDS =
        setOf(R.id.action_sort_directories_first, R.id.action_view_sort_path_specific)

    fun prepare(menu: Menu) {
        for (item in menu.items) {
            if (item.itemId !in KEPT_IDS) {
                item.isVisible = false
                // Its keyboard shortcut must not work either.
                item.isEnabled = false
            }
        }
        for (id in HIDDEN_VIEW_SORT_IDS) {
            menu.findItem(id)?.isVisible = false
        }
    }
}
