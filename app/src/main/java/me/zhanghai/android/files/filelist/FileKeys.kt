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
    OPEN, RENAME, CUT, COPY, COPY_PATH, PASTE, SELECT_ALL, DELETE, DELETE_PERMANENTLY, SEARCH,
    NEW_FOLDER, NEW_WINDOW, CLOSE_WINDOW, GO_TO, SHOW_HIDDEN, REFRESH, PROPERTIES, BACK, FORWARD,
    UP, CANCEL, ZOOM_IN, ZOOM_OUT, ZOOM_RESET
}

/**
 * The commands of a hardware keyboard in the file list, as in Windows File Explorer. Moving about
 * the list is [FileListKeyboard]'s. The F keys and Delete are media keys or missing on some tablet
 * keyboards, so each of their actions has another key as well.
 */
object FileKeys {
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
                // Plus is on the key of Equals.
                KeyEvent.KEYCODE_EQUALS, KeyEvent.KEYCODE_PLUS -> FileKeyAction.ZOOM_IN
                else -> null
            }
            ctrl -> when (keyCode) {
                KeyEvent.KEYCODE_X -> FileKeyAction.CUT
                KeyEvent.KEYCODE_C -> FileKeyAction.COPY
                KeyEvent.KEYCODE_V -> FileKeyAction.PASTE
                KeyEvent.KEYCODE_A -> FileKeyAction.SELECT_ALL
                KeyEvent.KEYCODE_F, KeyEvent.KEYCODE_E -> FileKeyAction.SEARCH
                KeyEvent.KEYCODE_L -> FileKeyAction.GO_TO
                KeyEvent.KEYCODE_N -> FileKeyAction.NEW_WINDOW
                KeyEvent.KEYCODE_W -> FileKeyAction.CLOSE_WINDOW
                KeyEvent.KEYCODE_H -> FileKeyAction.SHOW_HIDDEN
                KeyEvent.KEYCODE_R -> FileKeyAction.REFRESH
                KeyEvent.KEYCODE_EQUALS, KeyEvent.KEYCODE_PLUS, KeyEvent.KEYCODE_NUMPAD_ADD ->
                    FileKeyAction.ZOOM_IN
                KeyEvent.KEYCODE_MINUS, KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> FileKeyAction.ZOOM_OUT
                KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_NUMPAD_0 -> FileKeyAction.ZOOM_RESET
                KeyEvent.KEYCODE_D, KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_FORWARD_DEL ->
                    FileKeyAction.DELETE
                KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> FileKeyAction.RENAME
                else -> null
            }
            alt -> when (keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> FileKeyAction.BACK
                KeyEvent.KEYCODE_DPAD_RIGHT -> FileKeyAction.FORWARD
                KeyEvent.KEYCODE_DPAD_UP -> FileKeyAction.UP
                KeyEvent.KEYCODE_D -> FileKeyAction.GO_TO
                KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> FileKeyAction.PROPERTIES
                else -> null
            }
            shift -> when (keyCode) {
                KeyEvent.KEYCODE_FORWARD_DEL -> FileKeyAction.DELETE_PERMANENTLY
                else -> null
            }
            else -> when (keyCode) {
                KeyEvent.KEYCODE_F2 -> FileKeyAction.RENAME
                KeyEvent.KEYCODE_F3 -> FileKeyAction.SEARCH
                KeyEvent.KEYCODE_F4 -> FileKeyAction.GO_TO
                KeyEvent.KEYCODE_F5 -> FileKeyAction.REFRESH
                KeyEvent.KEYCODE_FORWARD_DEL -> FileKeyAction.DELETE
                KeyEvent.KEYCODE_DEL -> FileKeyAction.BACK
                KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> FileKeyAction.OPEN
                // Left alone, some versions of Android turn it into Back, which Escape is not.
                KeyEvent.KEYCODE_ESCAPE -> FileKeyAction.CANCEL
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
            FileKeyAction.NEW_WINDOW, FileKeyAction.CLOSE_WINDOW, FileKeyAction.GO_TO,
            FileKeyAction.SHOW_HIDDEN, FileKeyAction.REFRESH, FileKeyAction.CANCEL,
            FileKeyAction.ZOOM_IN, FileKeyAction.ZOOM_OUT, FileKeyAction.ZOOM_RESET -> true
            FileKeyAction.CUT, FileKeyAction.COPY, FileKeyAction.COPY_PATH, FileKeyAction.DELETE,
            FileKeyAction.DELETE_PERMANENTLY, FileKeyAction.PROPERTIES -> hasSelection
            FileKeyAction.OPEN, FileKeyAction.PASTE, FileKeyAction.SELECT_ALL, FileKeyAction.BACK,
            FileKeyAction.FORWARD, FileKeyAction.UP -> false
        }

    /** The keys of [shortcut] as they are written, such as Ctrl+Shift+N. */
    fun describe(shortcut: KeyboardShortcutInfo): String {
        val parts = mutableListOf<String>()
        if (shortcut.modifiers and KeyEvent.META_CTRL_ON != 0) {
            parts += "Ctrl"
        }
        if (shortcut.modifiers and KeyEvent.META_SHIFT_ON != 0) {
            parts += "Shift"
        }
        if (shortcut.modifiers and KeyEvent.META_ALT_ON != 0) {
            parts += "Alt"
        }
        parts += when (val keyCode = shortcut.keycode) {
            KeyEvent.KEYCODE_DPAD_UP -> "\u2191"
            KeyEvent.KEYCODE_DPAD_DOWN -> "\u2193"
            KeyEvent.KEYCODE_DPAD_LEFT -> "\u2190"
            KeyEvent.KEYCODE_DPAD_RIGHT -> "\u2192"
            KeyEvent.KEYCODE_MOVE_HOME -> "Home"
            KeyEvent.KEYCODE_MOVE_END -> "End"
            KeyEvent.KEYCODE_PAGE_DOWN -> "Page Down"
            KeyEvent.KEYCODE_SPACE -> "Space"
            KeyEvent.KEYCODE_ENTER -> "Enter"
            KeyEvent.KEYCODE_DEL -> "Backspace"
            KeyEvent.KEYCODE_FORWARD_DEL -> "Delete"
            KeyEvent.KEYCODE_ESCAPE -> "Esc"
            KeyEvent.KEYCODE_EQUALS -> "+"
            KeyEvent.KEYCODE_MINUS -> "-"
            else -> KeyEvent.keyCodeToString(keyCode).removePrefix("KEYCODE_")
        }
        return parts.joinToString("+")
    }

    /**
     * For the list of shortcuts that Android shows on Meta+/. A category lists files of many
     * folders, so nothing about the current folder works there.
     */
    fun helpGroup(context: Context, isCategory: Boolean = false): KeyboardShortcutGroup {
        val ctrl = KeyEvent.META_CTRL_ON
        val shift = KeyEvent.META_SHIFT_ON
        val alt = KeyEvent.META_ALT_ON
        val shortcuts = mutableListOf<Triple<Int, Int, Int>>()
        fun add(label: Int, keyCode: Int, modifiers: Int = 0, inCategory: Boolean = true) {
            if (inCategory || !isCategory) {
                shortcuts.add(Triple(label, keyCode, modifiers))
            }
        }
        add(R.string.lf_key_move, KeyEvent.KEYCODE_DPAD_DOWN)
        add(R.string.lf_key_first, KeyEvent.KEYCODE_MOVE_HOME)
        add(R.string.lf_key_last, KeyEvent.KEYCODE_MOVE_END)
        add(R.string.lf_key_page, KeyEvent.KEYCODE_PAGE_DOWN)
        add(R.string.lf_key_extend, KeyEvent.KEYCODE_DPAD_DOWN, shift)
        add(R.string.lf_key_move_only, KeyEvent.KEYCODE_DPAD_DOWN, ctrl)
        add(R.string.lf_key_space, KeyEvent.KEYCODE_SPACE)
        add(R.string.lf_key_toggle, KeyEvent.KEYCODE_SPACE, ctrl)
        add(R.string.lf_preview_open, KeyEvent.KEYCODE_ENTER)
        add(R.string.lf_key_back, KeyEvent.KEYCODE_DEL)
        add(R.string.lf_key_back, KeyEvent.KEYCODE_DPAD_LEFT, alt)
        add(R.string.lf_key_forward, KeyEvent.KEYCODE_DPAD_RIGHT, alt, false)
        add(R.string.file_list_action_navigate_up, KeyEvent.KEYCODE_DPAD_UP, alt, false)
        add(R.string.file_list_action_navigate_to, KeyEvent.KEYCODE_L, ctrl, false)
        add(R.string.file_list_action_navigate_to, KeyEvent.KEYCODE_D, alt, false)
        add(R.string.rename, KeyEvent.KEYCODE_F2)
        add(R.string.rename, KeyEvent.KEYCODE_ENTER, ctrl)
        add(R.string.cut, KeyEvent.KEYCODE_X, ctrl)
        add(R.string.copy, KeyEvent.KEYCODE_C, ctrl)
        add(R.string.paste, KeyEvent.KEYCODE_V, ctrl, false)
        add(R.string.file_list_action_copy_path, KeyEvent.KEYCODE_C, ctrl or shift)
        add(R.string.select_all, KeyEvent.KEYCODE_A, ctrl)
        add(R.string.delete, KeyEvent.KEYCODE_FORWARD_DEL)
        add(R.string.delete, KeyEvent.KEYCODE_D, ctrl)
        add(R.string.lf_key_delete_permanently, KeyEvent.KEYCODE_FORWARD_DEL, shift)
        add(R.string.file_item_action_properties, KeyEvent.KEYCODE_ENTER, alt)
        add(R.string.search, KeyEvent.KEYCODE_F, ctrl)
        add(R.string.search, KeyEvent.KEYCODE_F3)
        add(R.string.file_create_directory_title, KeyEvent.KEYCODE_N, ctrl or shift, false)
        add(R.string.file_list_action_new_task, KeyEvent.KEYCODE_N, ctrl, false)
        add(R.string.lf_key_close_window, KeyEvent.KEYCODE_W, ctrl)
        add(R.string.file_list_action_show_hidden_files, KeyEvent.KEYCODE_H, ctrl)
        add(R.string.refresh, KeyEvent.KEYCODE_F5)
        add(R.string.refresh, KeyEvent.KEYCODE_R, ctrl)
        add(R.string.lf_key_cancel, KeyEvent.KEYCODE_ESCAPE)
        add(R.string.lf_key_zoom_in, KeyEvent.KEYCODE_EQUALS, ctrl)
        add(R.string.lf_key_zoom_out, KeyEvent.KEYCODE_MINUS, ctrl)
        add(R.string.lf_key_zoom_reset, KeyEvent.KEYCODE_0, ctrl)
        add(R.string.shell_tab_home, KeyEvent.KEYCODE_1, ctrl, false)
        add(R.string.shell_tab_files, KeyEvent.KEYCODE_2, ctrl, false)
        add(R.string.shell_tab_recents, KeyEvent.KEYCODE_3, ctrl, false)
        add(R.string.shell_tab_settings, KeyEvent.KEYCODE_4, ctrl, false)
        add(R.string.lf_key_switch_pane, KeyEvent.KEYCODE_F6, 0, false)
        return KeyboardShortcutGroup(
            context.getString(R.string.file_list_title),
            shortcuts.map { (label, keyCode, modifiers) ->
                KeyboardShortcutInfo(context.getString(label), keyCode, modifiers)
            }
        )
    }
}
