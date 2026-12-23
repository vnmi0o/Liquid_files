/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.app

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import me.zhanghai.android.files.ui.GlassMenu

/** Leaving menus and screens with a hardware keyboard, on every screen of the app. */
object KeyboardBack {
    /** Before the views: an open menu takes Escape wherever the focus is. */
    fun closeMenu(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_ESCAPE || event.action != KeyEvent.ACTION_DOWN ||
            !GlassMenu.isOpen) {
            return false
        }
        GlassMenu.dismiss()
        return true
    }

    /** For keys that nothing on the screen took: Escape, Alt+Left and Backspace go back. */
    fun onKeyDown(activity: ComponentActivity, keyCode: Int, event: KeyEvent): Boolean {
        val isBack = when (keyCode) {
            KeyEvent.KEYCODE_ESCAPE -> event.hasNoModifiers()
            KeyEvent.KEYCODE_DPAD_LEFT -> event.hasModifiers(KeyEvent.META_ALT_ON)
            // In a text field it deletes, also when there is nothing left to delete.
            KeyEvent.KEYCODE_DEL -> event.hasNoModifiers() &&
                activity.currentFocus?.onCheckIsTextEditor() != true
            else -> false
        }
        if (!isBack || event.repeatCount != 0) {
            return false
        }
        activity.onBackPressedDispatcher.onBackPressed()
        return true
    }
}
