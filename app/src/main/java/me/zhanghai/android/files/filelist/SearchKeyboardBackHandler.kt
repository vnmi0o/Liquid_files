/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.app.Activity
import android.os.Build
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.window.OnBackInvokedCallback
import androidx.activity.OnBackPressedCallback
import androidx.core.content.getSystemService
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/** While searching with the keyboard open, the first back only hides the keyboard. */
fun shouldBackOnlyHideKeyboard(isSearching: Boolean, isKeyboardVisible: Boolean): Boolean =
    isSearching && isKeyboardVisible

/**
 * On Android 13+ the toolbar registers its own window back callback while the search view is
 * expanded, which collapses the search before the activity's dispatcher sees the back. A window
 * callback with a higher priority sits in front of it; older versions use the dispatcher.
 */
class SearchKeyboardBackHandler(
    private val view: View,
    private val activity: Activity,
    private val collapseSearch: () -> Unit,
    private val isSearching: () -> Boolean
) : OnBackPressedCallback(false) {
    private var windowCallback: OnBackInvokedCallback? = null

    fun update() {
        val searching = isSearching()
        isEnabled = searching
        if (Build.VERSION.SDK_INT >= 33) {
            if (searching) {
                register()
            } else {
                unregister()
            }
        }
    }

    fun detach() {
        if (Build.VERSION.SDK_INT >= 33) {
            unregister()
        }
    }

    private fun register() {
        if (windowCallback != null) {
            return
        }
        val callback = OnBackInvokedCallback { handleBack() }
        windowCallback = callback
        activity.onBackInvokedDispatcher.registerOnBackInvokedCallback(WINDOW_PRIORITY, callback)
    }

    private fun unregister() {
        val callback = windowCallback ?: return
        windowCallback = null
        activity.onBackInvokedDispatcher.unregisterOnBackInvokedCallback(callback)
    }

    override fun handleOnBackPressed() {
        handleBack()
    }

    private fun handleBack() {
        val insets = ViewCompat.getRootWindowInsets(view)
        val keyboardVisible = insets?.isVisible(WindowInsetsCompat.Type.ime()) == true
        if (shouldBackOnlyHideKeyboard(isSearching(), keyboardVisible)) {
            view.context.getSystemService<InputMethodManager>()
                ?.hideSoftInputFromWindow(view.windowToken, 0)
            return
        }
        collapseSearch()
    }

    private companion object {
        const val WINDOW_PRIORITY = 1_000_001
    }
}
