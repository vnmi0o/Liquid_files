/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.sync

import android.app.Dialog
import android.content.DialogInterface
import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.WindowManager
import android.widget.EditText
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.setFragmentResult
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputLayout
import kotlinx.parcelize.Parcelize
import me.zhanghai.android.files.R
import me.zhanghai.android.files.util.ParcelableArgs
import me.zhanghai.android.files.util.args

/** Asks for the text of one setting. Keeps it across a rotation, and stays open if it is wrong. */
class SyncInputDialogFragment : AppCompatDialogFragment() {
    private val args by args<Args>()

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val builder = MaterialAlertDialogBuilder(requireContext(), theme)
        val view = LayoutInflater.from(builder.context).inflate(R.layout.sync_input_dialog, null)
        val message = view.findViewById<TextView>(R.id.syncInputMessage)
        val layout = view.findViewById<TextInputLayout>(R.id.syncInputLayout)
        val edit = view.findViewById<EditText>(R.id.syncInputEdit)
        message.isVisible = args.messageRes != 0
        if (args.messageRes != 0) {
            message.setText(args.messageRes)
        }
        edit.inputType = when {
            args.input == SyncInput.NUMBER -> InputType.TYPE_CLASS_NUMBER
            args.input == SyncInput.PASSWORD ->
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            args.input.isMultiLine -> InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            else -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        if (args.input == SyncInput.PATTERNS) {
            edit.minLines = 4
        }
        edit.setText(args.text)
        // A long document is read from its start, a short value is edited at its end.
        edit.setSelection(if (args.input == SyncInput.JSON) 0 else edit.length())
        edit.doAfterTextChanged { layout.error = null }
        val dialog = builder
            .setTitle(args.titleRes)
            .setView(view)
            .setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        // Its own listener would close the dialog even if the text is wrong.
        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                val text = edit.text.toString()
                if (args.input.accepts(text, args.min, args.max)) {
                    setFragmentResult(RESULT, bundleOf(RESULT_KEY to args.key, RESULT_TEXT to text))
                    dismiss()
                } else {
                    layout.error = errorText()
                }
            }
        }
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        edit.requestFocus()
        return dialog
    }

    private fun errorText(): String =
        when (args.input) {
            SyncInput.NUMBER -> getString(R.string.sync_settings_bad_number, args.min, args.max)
            SyncInput.SIZE -> getString(R.string.sync_settings_bad_size)
            SyncInput.JSON -> getString(R.string.sync_settings_bad_json)
            else -> getString(R.string.sync_settings_bad_address)
        }

    companion object {
        const val RESULT = "sync_input"
        const val RESULT_KEY = "key"
        const val RESULT_TEXT = "text"
    }

    @Parcelize
    class Args(
        val key: String,
        @StringRes val titleRes: Int,
        @StringRes val messageRes: Int,
        val input: SyncInput,
        val text: String,
        val min: Long,
        val max: Long
    ) : ParcelableArgs
}
