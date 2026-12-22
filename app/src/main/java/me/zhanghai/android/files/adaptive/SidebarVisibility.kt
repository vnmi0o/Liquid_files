/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import me.zhanghai.android.files.R
import me.zhanghai.android.files.app.application

/** Whether the user last left the sidebar showing; kept across restarts. */
object SidebarVisibility {
    private val preferences: SharedPreferences
        get() = PreferenceManager.getDefaultSharedPreferences(application)

    private val key: String
        get() = application.getString(R.string.pref_key_lf_sidebar_visible)

    var isVisible: Boolean
        get() = preferences.getBoolean(key, true)
        set(value) {
            preferences.edit { putBoolean(key, value) }
        }
}
