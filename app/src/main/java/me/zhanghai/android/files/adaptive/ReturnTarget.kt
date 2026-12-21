/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

/**
 * Remembers which tab a folder was opened from, so Back goes there first. It is dropped as soon
 * as the user moves to a different folder or picks a tab themselves.
 */
class ReturnTarget<T : Any> {
    var tabId = NO_TAB
        private set
    private var path: T? = null
    private var seen = false

    val isArmed: Boolean
        get() = tabId != NO_TAB

    /** [target] is the folder being opened, or null when it is not known yet. */
    fun arm(fromTab: Int, target: T?) {
        tabId = fromTab
        path = target
        seen = false
    }

    fun clear() {
        tabId = NO_TAB
        path = null
        seen = false
    }

    fun onPathChanged(changed: T) {
        if (!isArmed) {
            return
        }
        val target = path
        when {
            target == null -> {
                path = changed
                seen = true
            }
            changed == target -> seen = true
            seen -> clear()
        }
    }

    /** Returns the tab to go back to and disarms, or [NO_TAB]. */
    fun consume(): Int {
        val result = tabId
        clear()
        return result
    }

    companion object {
        const val NO_TAB = -1
    }
}
