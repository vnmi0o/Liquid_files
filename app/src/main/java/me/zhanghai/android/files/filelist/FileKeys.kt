/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.content.Context
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import androidx.annotation.StringRes
import me.zhanghai.android.files.R

enum class FileKeyAction {
    OPEN, RENAME, CUT, COPY, COPY_PATH, PASTE, SELECT_ALL, DELETE, DELETE_PERMANENTLY, SEARCH,
    NEW_FOLDER, NEW_WINDOW, CLOSE_WINDOW, GO_TO, SHOW_HIDDEN, REFRESH, PROPERTIES, BACK, FORWARD,
    UP, CANCEL, ZOOM_IN, ZOOM_OUT, ZOOM_RESET
}

/** A key with its Ctrl, Shift and Alt, as [KeyEvent] meta flags. */
data class KeyCombo(val keyCode: Int, val modifiers: Int = 0)

private const val CTRL = KeyEvent.META_CTRL_ON
private const val SHIFT = KeyEvent.META_SHIFT_ON
private const val ALT = KeyEvent.META_ALT_ON

/**
 * The commands whose keys can be changed, in the order they are listed in. The F keys and Delete
 * are media keys or missing on some tablet keyboards, so each of their commands has another key as
 * well. [extras] work like [defaults] and are not worth listing.
 */
enum class KeyCommand(
    @StringRes val label: Int,
    val action: FileKeyAction?,
    val defaults: List<KeyCombo>,
    val extras: List<KeyCombo> = emptyList(),
    val inCategory: Boolean = true
) {
    RENAME(
        R.string.rename, FileKeyAction.RENAME,
        listOf(KeyCombo(KeyEvent.KEYCODE_F2), KeyCombo(KeyEvent.KEYCODE_ENTER, CTRL))
    ),
    CUT(R.string.cut, FileKeyAction.CUT, listOf(KeyCombo(KeyEvent.KEYCODE_X, CTRL))),
    COPY(R.string.copy, FileKeyAction.COPY, listOf(KeyCombo(KeyEvent.KEYCODE_C, CTRL))),
    PASTE(
        R.string.paste, FileKeyAction.PASTE, listOf(KeyCombo(KeyEvent.KEYCODE_V, CTRL)),
        inCategory = false
    ),
    COPY_PATH(
        R.string.file_list_action_copy_path, FileKeyAction.COPY_PATH,
        listOf(KeyCombo(KeyEvent.KEYCODE_C, CTRL or SHIFT))
    ),
    SELECT_ALL(
        R.string.select_all, FileKeyAction.SELECT_ALL, listOf(KeyCombo(KeyEvent.KEYCODE_A, CTRL))
    ),
    DELETE(
        R.string.delete, FileKeyAction.DELETE,
        listOf(KeyCombo(KeyEvent.KEYCODE_FORWARD_DEL), KeyCombo(KeyEvent.KEYCODE_D, CTRL)),
        listOf(
            KeyCombo(KeyEvent.KEYCODE_DEL, CTRL), KeyCombo(KeyEvent.KEYCODE_FORWARD_DEL, CTRL)
        )
    ),
    DELETE_PERMANENTLY(
        R.string.lf_key_delete_permanently, FileKeyAction.DELETE_PERMANENTLY,
        listOf(KeyCombo(KeyEvent.KEYCODE_FORWARD_DEL, SHIFT))
    ),
    PROPERTIES(
        R.string.file_item_action_properties, FileKeyAction.PROPERTIES,
        listOf(KeyCombo(KeyEvent.KEYCODE_ENTER, ALT))
    ),
    SEARCH(
        R.string.search, FileKeyAction.SEARCH,
        listOf(KeyCombo(KeyEvent.KEYCODE_F, CTRL), KeyCombo(KeyEvent.KEYCODE_F3)),
        listOf(KeyCombo(KeyEvent.KEYCODE_E, CTRL))
    ),
    NEW_FOLDER(
        R.string.file_create_directory_title, FileKeyAction.NEW_FOLDER,
        listOf(KeyCombo(KeyEvent.KEYCODE_N, CTRL or SHIFT)), inCategory = false
    ),
    NEW_WINDOW(
        R.string.file_list_action_new_task, FileKeyAction.NEW_WINDOW,
        listOf(KeyCombo(KeyEvent.KEYCODE_N, CTRL)), inCategory = false
    ),
    CLOSE_WINDOW(
        R.string.lf_key_close_window, FileKeyAction.CLOSE_WINDOW,
        listOf(KeyCombo(KeyEvent.KEYCODE_W, CTRL))
    ),
    BACK(
        R.string.lf_key_back, FileKeyAction.BACK,
        listOf(KeyCombo(KeyEvent.KEYCODE_DEL), KeyCombo(KeyEvent.KEYCODE_DPAD_LEFT, ALT))
    ),
    FORWARD(
        R.string.lf_key_forward, FileKeyAction.FORWARD,
        listOf(KeyCombo(KeyEvent.KEYCODE_DPAD_RIGHT, ALT)), inCategory = false
    ),
    UP(
        R.string.file_list_action_navigate_up, FileKeyAction.UP,
        listOf(KeyCombo(KeyEvent.KEYCODE_DPAD_UP, ALT)), inCategory = false
    ),
    GO_TO(
        R.string.file_list_action_navigate_to, FileKeyAction.GO_TO,
        listOf(KeyCombo(KeyEvent.KEYCODE_L, CTRL), KeyCombo(KeyEvent.KEYCODE_D, ALT)),
        listOf(KeyCombo(KeyEvent.KEYCODE_F4)), inCategory = false
    ),
    SHOW_HIDDEN(
        R.string.file_list_action_show_hidden_files, FileKeyAction.SHOW_HIDDEN,
        listOf(KeyCombo(KeyEvent.KEYCODE_H, CTRL))
    ),
    REFRESH(
        R.string.refresh, FileKeyAction.REFRESH,
        listOf(KeyCombo(KeyEvent.KEYCODE_F5), KeyCombo(KeyEvent.KEYCODE_R, CTRL))
    ),
    ZOOM_IN(
        R.string.lf_key_zoom_in, FileKeyAction.ZOOM_IN,
        listOf(KeyCombo(KeyEvent.KEYCODE_EQUALS, CTRL)),
        listOf(KeyCombo(KeyEvent.KEYCODE_EQUALS, CTRL or SHIFT))
    ),
    ZOOM_OUT(
        R.string.lf_key_zoom_out, FileKeyAction.ZOOM_OUT,
        listOf(KeyCombo(KeyEvent.KEYCODE_MINUS, CTRL))
    ),
    ZOOM_RESET(
        R.string.lf_key_zoom_reset, FileKeyAction.ZOOM_RESET,
        listOf(KeyCombo(KeyEvent.KEYCODE_0, CTRL))
    ),
    HOME(
        R.string.shell_tab_home, null, listOf(KeyCombo(KeyEvent.KEYCODE_1, CTRL)),
        inCategory = false
    ),
    FILES(
        R.string.shell_tab_files, null, listOf(KeyCombo(KeyEvent.KEYCODE_2, CTRL)),
        inCategory = false
    ),
    RECENTS(
        R.string.shell_tab_recents, null, listOf(KeyCombo(KeyEvent.KEYCODE_3, CTRL)),
        inCategory = false
    ),
    SYNC(
        R.string.shell_tab_sync, null, listOf(KeyCombo(KeyEvent.KEYCODE_4, CTRL)),
        inCategory = false
    ),
    SETTINGS(
        R.string.shell_tab_settings, null, listOf(KeyCombo(KeyEvent.KEYCODE_5, CTRL)),
        listOf(KeyCombo(KeyEvent.KEYCODE_COMMA, CTRL)), inCategory = false
    ),
    SWITCH_PANE(
        R.string.lf_key_switch_pane, null, listOf(KeyCombo(KeyEvent.KEYCODE_F6)),
        inCategory = false
    )
}

/**
 * The commands of a hardware keyboard in the file list, as in Windows File Explorer. Moving about
 * the list is [FileListKeyboard]'s. A key that the user chose for a command, in [KeyBindings], takes
 * the place of that command's defaults and wins over another command's.
 */
object FileKeys {
    fun combo(
        keyCode: Int,
        ctrl: Boolean = false,
        shift: Boolean = false,
        alt: Boolean = false
    ): KeyCombo =
        KeyCombo(
            // The keys of the number pad are the keys beside it, and Plus is on the key of Equals.
            when (keyCode) {
                KeyEvent.KEYCODE_NUMPAD_ENTER -> KeyEvent.KEYCODE_ENTER
                KeyEvent.KEYCODE_PLUS, KeyEvent.KEYCODE_NUMPAD_ADD -> KeyEvent.KEYCODE_EQUALS
                KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> KeyEvent.KEYCODE_MINUS
                in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 ->
                    KeyEvent.KEYCODE_0 + (keyCode - KeyEvent.KEYCODE_NUMPAD_0)
                else -> keyCode
            },
            (if (ctrl) CTRL else 0) or (if (shift) SHIFT else 0) or (if (alt) ALT else 0)
        )

    fun commandFor(combo: KeyCombo, custom: Map<KeyCommand, KeyCombo>): KeyCommand? =
        custom.entries.firstOrNull { it.value == combo }?.key
            ?: KeyCommand.values().firstOrNull {
                it !in custom && (combo in it.defaults || combo in it.extras)
            }

    /** The keys that run [command] now, which is none if another command took them. */
    fun keysFor(command: KeyCommand, custom: Map<KeyCommand, KeyCombo>): List<KeyCombo> =
        custom[command]?.let { listOf(it) } ?: command.defaults.filter { it !in custom.values }

    /** Whether some command has [combo] to begin with, so no menu may act on it once changed. */
    fun isDefault(combo: KeyCombo): Boolean =
        KeyCommand.values().any { combo in it.defaults || combo in it.extras }

    /** A null [combo] gives [command] its defaults back. A key only ever has one command. */
    fun withBinding(
        custom: Map<KeyCommand, KeyCombo>,
        command: KeyCommand,
        combo: KeyCombo?
    ): Map<KeyCommand, KeyCombo> =
        if (combo == null) {
            custom - command
        } else {
            custom.filterValues { it != combo } + (command to combo)
        }

    /** Keys that type, move about the list or leave a screen cannot be given to a command. */
    fun isAssignable(combo: KeyCombo): Boolean {
        val ctrl = combo.modifiers and CTRL != 0
        val alt = combo.modifiers and ALT != 0
        if (ctrl && alt) {
            return false
        }
        return when (combo.keyCode) {
            KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_SPACE,
            KeyEvent.KEYCODE_BACK -> false
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MOVE_HOME, KeyEvent.KEYCODE_MOVE_END,
            KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_PAGE_DOWN -> alt
            in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12, KeyEvent.KEYCODE_DEL,
            KeyEvent.KEYCODE_FORWARD_DEL -> true
            else -> ctrl || alt
        }
    }

    fun encode(custom: Map<KeyCommand, KeyCombo>): String =
        custom.entries.joinToString(";") { (command, combo) ->
            "${command.name}=${combo.keyCode}:${combo.modifiers}"
        }

    /** Skips what it cannot read, such as a command that a later version no longer has. */
    fun decode(text: String?): Map<KeyCommand, KeyCombo> =
        text.orEmpty().split(';').mapNotNull { entry ->
            val command = KeyCommand.values()
                .firstOrNull { it.name == entry.substringBefore('=') }
                ?: return@mapNotNull null
            val keys = entry.substringAfter('=').split(':').mapNotNull { it.toIntOrNull() }
            if (keys.size == 2) command to KeyCombo(keys[0], keys[1]) else null
        }.toMap()

    fun actionFor(
        keyCode: Int,
        ctrl: Boolean = false,
        shift: Boolean = false,
        alt: Boolean = false,
        meta: Boolean = false,
        custom: Map<KeyCommand, KeyCombo> = emptyMap()
    ): FileKeyAction? {
        if (meta || ctrl && alt) {
            return null
        }
        val combo = combo(keyCode, ctrl, shift, alt)
        // Opening and leaving keep their keys whatever is chosen.
        if (combo.modifiers == 0) {
            when (combo.keyCode) {
                KeyEvent.KEYCODE_ENTER -> return FileKeyAction.OPEN
                // Left alone, some versions of Android turn it into Back, which Escape is not.
                KeyEvent.KEYCODE_ESCAPE -> return FileKeyAction.CANCEL
            }
        }
        return commandFor(combo, custom)?.action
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

    /** The keys of [combo] as they are written, such as Ctrl+Shift+N. */
    fun describe(combo: KeyCombo): String {
        val parts = mutableListOf<String>()
        if (combo.modifiers and CTRL != 0) {
            parts += "Ctrl"
        }
        if (combo.modifiers and SHIFT != 0) {
            parts += "Shift"
        }
        if (combo.modifiers and ALT != 0) {
            parts += "Alt"
        }
        parts += when (val keyCode = combo.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> "\u2191"
            KeyEvent.KEYCODE_DPAD_DOWN -> "\u2193"
            KeyEvent.KEYCODE_DPAD_LEFT -> "\u2190"
            KeyEvent.KEYCODE_DPAD_RIGHT -> "\u2192"
            KeyEvent.KEYCODE_MOVE_HOME -> "Home"
            KeyEvent.KEYCODE_MOVE_END -> "End"
            KeyEvent.KEYCODE_PAGE_UP -> "Page Up"
            KeyEvent.KEYCODE_PAGE_DOWN -> "Page Down"
            KeyEvent.KEYCODE_ENTER -> "Enter"
            KeyEvent.KEYCODE_DEL -> "Backspace"
            KeyEvent.KEYCODE_FORWARD_DEL -> "Delete"
            KeyEvent.KEYCODE_EQUALS -> "+"
            KeyEvent.KEYCODE_MINUS -> "-"
            KeyEvent.KEYCODE_COMMA -> ","
            else -> KeyEvent.keyCodeToString(keyCode).removePrefix("KEYCODE_")
        }
        return parts.joinToString("+")
    }

    /**
     * For the list of shortcuts that Android shows on Meta+/. A category lists files of many
     * folders, so nothing about the current folder works there.
     */
    fun helpGroup(
        context: Context,
        isCategory: Boolean = false,
        custom: Map<KeyCommand, KeyCombo> = KeyBindings.custom
    ): KeyboardShortcutGroup {
        val shortcuts = mutableListOf<KeyboardShortcutInfo>()
        fun add(label: Int, keyCode: Int, modifiers: Int = 0) {
            shortcuts.add(KeyboardShortcutInfo(context.getString(label), keyCode, modifiers))
        }
        add(R.string.lf_key_move, KeyEvent.KEYCODE_DPAD_DOWN)
        add(R.string.lf_key_first, KeyEvent.KEYCODE_MOVE_HOME)
        add(R.string.lf_key_last, KeyEvent.KEYCODE_MOVE_END)
        add(R.string.lf_key_page, KeyEvent.KEYCODE_PAGE_DOWN)
        add(R.string.lf_key_extend, KeyEvent.KEYCODE_DPAD_DOWN, SHIFT)
        add(R.string.lf_key_move_only, KeyEvent.KEYCODE_DPAD_DOWN, CTRL)
        add(R.string.lf_key_space, KeyEvent.KEYCODE_SPACE)
        add(R.string.lf_key_toggle, KeyEvent.KEYCODE_SPACE, CTRL)
        add(R.string.lf_preview_open, KeyEvent.KEYCODE_ENTER)
        add(R.string.lf_key_cancel, KeyEvent.KEYCODE_ESCAPE)
        for (command in KeyCommand.values()) {
            if (command.inCategory || !isCategory) {
                for (combo in keysFor(command, custom)) {
                    add(command.label, combo.keyCode, combo.modifiers)
                }
            }
        }
        return KeyboardShortcutGroup(context.getString(R.string.file_list_title), shortcuts)
    }
}
