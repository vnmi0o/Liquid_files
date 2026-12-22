/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.content.Context
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import me.zhanghai.android.files.R

enum class FileKeyAction {
    OPEN, RENAME, CUT, COPY, COPY_PATH, PASTE, SELECT_ALL, DELETE, SEARCH, NEW_FOLDER, REFRESH, UP
}

/**
 * What the keys of a hardware keyboard do in the file list. The F keys and Delete are media keys
 * or missing on some tablet keyboards, so each of their actions has another key as well.
 */
object FileKeys {
    fun isEnter(keyCode: Int): Boolean =
        keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER

    fun actionFor(
        keyCode: Int,
        ctrl: Boolean = false,
        shift: Boolean = false,
        alt: Boolean = false,
        meta: Boolean = false
    ): FileKeyAction? =
        when {
            meta -> null
            ctrl && alt -> null
            ctrl && shift -> when (keyCode) {
                KeyEvent.KEYCODE_N -> FileKeyAction.NEW_FOLDER
                KeyEvent.KEYCODE_C -> FileKeyAction.COPY_PATH
                else -> null
            }
            ctrl -> when (keyCode) {
                KeyEvent.KEYCODE_X -> FileKeyAction.CUT
                KeyEvent.KEYCODE_C -> FileKeyAction.COPY
                KeyEvent.KEYCODE_V -> FileKeyAction.PASTE
                KeyEvent.KEYCODE_A -> FileKeyAction.SELECT_ALL
                KeyEvent.KEYCODE_F -> FileKeyAction.SEARCH
                KeyEvent.KEYCODE_R -> FileKeyAction.REFRESH
                KeyEvent.KEYCODE_D, KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_FORWARD_DEL ->
                    FileKeyAction.DELETE
                KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> FileKeyAction.RENAME
                else -> null
            }
            alt -> when (keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_UP -> FileKeyAction.UP
                else -> null
            }
            shift -> null
            else -> when (keyCode) {
                KeyEvent.KEYCODE_F2 -> FileKeyAction.RENAME
                KeyEvent.KEYCODE_F5 -> FileKeyAction.REFRESH
                KeyEvent.KEYCODE_FORWARD_DEL -> FileKeyAction.DELETE
                KeyEvent.KEYCODE_DEL -> FileKeyAction.UP
                KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> FileKeyAction.OPEN
                else -> null
            }
        }

    /**
     * Whether [action] may run while the cursor is in a text field, which has already left the key
     * alone. After selecting search results the cursor is still in the search field.
     */
    fun isAllowedInText(action: FileKeyAction, hasSelection: Boolean): Boolean =
        when (action) {
            FileKeyAction.RENAME, FileKeyAction.SEARCH, FileKeyAction.NEW_FOLDER,
            FileKeyAction.REFRESH -> true
            FileKeyAction.CUT, FileKeyAction.COPY, FileKeyAction.COPY_PATH, FileKeyAction.DELETE ->
                hasSelection
            FileKeyAction.OPEN, FileKeyAction.PASTE, FileKeyAction.SELECT_ALL, FileKeyAction.UP ->
                false
        }

    /** For the list of shortcuts that Android shows on Meta+/. */
    fun helpGroup(context: Context): KeyboardShortcutGroup {
        val ctrl = KeyEvent.META_CTRL_ON
        val ctrlShift = ctrl or KeyEvent.META_SHIFT_ON
        val shortcuts = listOf(
            Triple(R.string.lf_preview_open, KeyEvent.KEYCODE_ENTER, 0),
            Triple(R.string.rename, KeyEvent.KEYCODE_F2, 0),
            Triple(R.string.rename, KeyEvent.KEYCODE_ENTER, ctrl),
            Triple(R.string.cut, KeyEvent.KEYCODE_X, ctrl),
            Triple(R.string.copy, KeyEvent.KEYCODE_C, ctrl),
            Triple(R.string.paste, KeyEvent.KEYCODE_V, ctrl),
            Triple(R.string.file_list_action_copy_path, KeyEvent.KEYCODE_C, ctrlShift),
            Triple(R.string.select_all, KeyEvent.KEYCODE_A, ctrl),
            Triple(R.string.delete, KeyEvent.KEYCODE_FORWARD_DEL, 0),
            Triple(R.string.delete, KeyEvent.KEYCODE_D, ctrl),
            Triple(R.string.search, KeyEvent.KEYCODE_F, ctrl),
            Triple(R.string.file_create_directory_title, KeyEvent.KEYCODE_N, ctrlShift),
            Triple(R.string.refresh, KeyEvent.KEYCODE_F5, 0),
            Triple(R.string.refresh, KeyEvent.KEYCODE_R, ctrl),
            Triple(R.string.file_list_action_navigate_up, KeyEvent.KEYCODE_DEL, 0),
            Triple(
                R.string.file_list_action_navigate_up, KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.META_ALT_ON
            )
        )
        return KeyboardShortcutGroup(
            context.getString(R.string.file_list_title),
            shortcuts.map { (label, keyCode, modifiers) ->
                KeyboardShortcutInfo(context.getString(label), keyCode, modifiers)
            }
        )
    }
}
