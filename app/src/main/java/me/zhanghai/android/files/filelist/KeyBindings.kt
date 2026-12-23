/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.view.KeyEvent
import me.zhanghai.android.files.app.defaultSharedPreferences

/** The keys that the user chose for commands, over the defaults in [KeyCommand]. */
object KeyBindings {
    private const val PREFERENCE_KEY = "key_key_bindings"

    private var cached: Map<KeyCommand, KeyCombo>? = null

    var custom: Map<KeyCommand, KeyCombo>
        get() = cached
            ?: FileKeys.decode(defaultSharedPreferences.getString(PREFERENCE_KEY, null))
                .also { cached = it }
        set(value) {
            cached = value
            defaultSharedPreferences.edit()
                .putString(PREFERENCE_KEY, FileKeys.encode(value))
                .apply()
        }

    fun comboOf(event: KeyEvent): KeyCombo =
        FileKeys.combo(
            event.keyCode, event.isCtrlPressed, event.isShiftPressed, event.isAltPressed
        )

    fun commandOf(event: KeyEvent): KeyCommand? =
        if (event.isMetaPressed) null else FileKeys.commandFor(comboOf(event), custom)
}
