/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.settings

import android.app.Dialog
import android.content.DialogInterface
import android.os.Bundle
import android.util.TypedValue
import android.view.KeyEvent
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDialogFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import me.zhanghai.android.files.R
import me.zhanghai.android.files.filelist.FileKeys
import me.zhanghai.android.files.filelist.KeyBindings
import me.zhanghai.android.files.filelist.KeyCombo
import me.zhanghai.android.files.filelist.KeyCommand
import me.zhanghai.android.files.util.dpToDimensionPixelSize
import me.zhanghai.android.files.util.layoutInflater

/** Every command with its keys. Choosing one waits for the keys it should have instead. */
class KeyBindingsDialogFragment : AppCompatDialogFragment() {
    private val keyTexts = mutableMapOf<KeyCommand, TextView>()

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val builder = MaterialAlertDialogBuilder(requireContext(), theme)
        val context = builder.context
        val view = context.layoutInflater.inflate(R.layout.lf_key_bindings, null)
        val rows = view.findViewById<LinearLayout>(R.id.keyBindingRows)
        val background = TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackground, background, true)
        keyTexts.clear()
        for (command in KeyCommand.values()) {
            val row = context.layoutInflater.inflate(R.layout.lf_properties_row, rows, false)
            row.findViewById<TextView>(R.id.propertyLabel).setText(command.label)
            keyTexts[command] = row.findViewById(R.id.propertyValue)
            row.minimumHeight = context.dpToDimensionPixelSize(48)
            row.setBackgroundResource(background.resourceId)
            row.setOnClickListener { capture(command) }
            rows.addView(row)
        }
        showKeys()
        return builder
            .setTitle(R.string.lf_key_shortcuts_title)
            .setView(view)
            .setPositiveButton(android.R.string.ok, null)
            .setNeutralButton(R.string.lf_key_reset_all, null)
            .create()
            .apply {
                // Set here so that pressing it leaves the list open.
                setOnShowListener {
                    getButton(DialogInterface.BUTTON_NEUTRAL).setOnClickListener {
                        KeyBindings.custom = emptyMap()
                        showKeys()
                    }
                }
            }
    }

    private fun showKeys() {
        val custom = KeyBindings.custom
        for ((command, text) in keyTexts) {
            text.text = FileKeys.keysFor(command, custom)
                .joinToString(", ") { FileKeys.describe(it) }
                .ifEmpty { getString(R.string.lf_key_none) }
        }
    }

    private fun capture(command: KeyCommand) {
        val dialog: AlertDialog = MaterialAlertDialogBuilder(requireContext(), theme)
            .setTitle(command.label)
            .setMessage(R.string.lf_key_press)
            .setNeutralButton(R.string.lf_key_default) { _, _ -> assign(command, null) }
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        dialog.setOnKeyListener { _, keyCode, event ->
            if (event.action != KeyEvent.ACTION_DOWN || KeyEvent.isModifierKey(keyCode) ||
                isForDialog(keyCode, event)) {
                return@setOnKeyListener false
            }
            val combo = KeyBindings.comboOf(event)
            if (!event.isMetaPressed && FileKeys.isAssignable(combo)) {
                assign(command, combo)
                dialog.dismiss()
            } else {
                dialog.setMessage(getString(R.string.lf_key_not_allowed))
            }
            true
        }
        dialog.show()
    }

    /** The keys that reach the buttons and close the dialog. */
    private fun isForDialog(keyCode: Int, event: KeyEvent): Boolean =
        when (keyCode) {
            KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_TAB -> true
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_SPACE,
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT -> !event.isCtrlPressed && !event.isAltPressed
            else -> false
        }

    private fun assign(command: KeyCommand, combo: KeyCombo?) {
        KeyBindings.custom = FileKeys.withBinding(KeyBindings.custom, command, combo)
        showKeys()
    }
}
