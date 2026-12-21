/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.activity.OnBackPressedDispatcher
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/** While searching with the keyboard open, the first back only hides the keyboard. */
fun shouldBackOnlyHideKeyboard(isSearching: Boolean, isKeyboardVisible: Boolean): Boolean =
    isSearching && isKeyboardVisible

class SearchKeyboardBackHandler(
    private val view: View,
    private val dispatcher: OnBackPressedDispatcher,
    private val isSearching: () -> Boolean
) : OnBackPressedCallback(false) {
    fun update() {
        isEnabled = isSearching()
    }

    override fun handleOnBackPressed() {
        val insets = ViewCompat.getRootWindowInsets(view)
        val keyboardVisible = insets?.isVisible(WindowInsetsCompat.Type.ime()) == true
        if (shouldBackOnlyHideKeyboard(isSearching(), keyboardVisible)) {
            ViewCompat.getWindowInsetsController(view)?.hide(WindowInsetsCompat.Type.ime())
            return
        }
        isEnabled = false
        dispatcher.onBackPressed()
        isEnabled = isSearching()
    }
}
