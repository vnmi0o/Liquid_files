/*
 * Copyright (c) 2018 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.app.Dialog
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Button
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.fragment.app.Fragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.parcelize.Parcelize
import me.zhanghai.android.files.R
import me.zhanghai.android.files.trash.TrashManager
import me.zhanghai.android.files.util.ParcelableArgs
import me.zhanghai.android.files.util.args
import me.zhanghai.android.files.util.getQuantityString
import me.zhanghai.android.files.util.putArgs
import me.zhanghai.android.files.util.show

class ConfirmDeleteFilesDialogFragment : AppCompatDialogFragment() {
    private val args by args<Args>()

    private val listener: Listener
        get() = requireParentFragment() as Listener

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        // Decided once, here: what the message says is exactly what the button does.
        val trashable = TrashManager.findTrashable(args.files.map { it.path })
        if (!args.permanently && trashable.isNotEmpty()) {
            return createTrashDialog(
                args.files.filterTo(FileItemSet()) { it.path in trashable },
                args.files.filterTo(FileItemSet()) { it.path !in trashable }
            )
        }
        val files = args.files
        val message = if (files.size == 1) {
            val file = files.single()
            val messageRes = if (file.attributesNoFollowLinks.isDirectory) {
                R.string.file_delete_message_directory_format
            } else {
                R.string.file_delete_message_file_format
            }
            getString(messageRes, file.name)
        } else {
            val allDirectories = files.all { it.attributesNoFollowLinks.isDirectory }
            val allFiles = files.none { it.attributesNoFollowLinks.isDirectory }
            val messageRes = when {
                allDirectories -> R.plurals.file_delete_message_multiple_directories_format
                allFiles -> R.plurals.file_delete_message_multiple_files_format
                else -> R.plurals.file_delete_message_multiple_mixed_format
            }
            getQuantityString(messageRes, files.size, files.size)
        }
        return MaterialAlertDialogBuilder(requireContext(), theme)
            .setMessage(
                if (TrashManager.isEnabled && !args.permanently) {
                    "$message$noteText\n\n${getString(R.string.lf_trash_delete_unavailable)}"
                } else {
                    "$message$noteText"
                }
            )
            .setPositiveButton(R.string.delete) { _, _ -> listener.deleteFiles(files) }
            .setNegativeButton(android.R.string.cancel, null)
            .create()
            .apply {
                setOnShowListener {
                    getButton(AlertDialog.BUTTON_POSITIVE)
                        ?.setTextColor(context.getColor(R.color.lf_destructive))
                    focusOnFirstKey(getButton(AlertDialog.BUTTON_POSITIVE))
                }
            }
    }

    override fun onStart() {
        super.onStart()

        // With a keyboard the button bar takes focus first, and lit up as a grey slab. This has
        // to be turned off before it gets that focus.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            dialog?.findViewById<View>(androidx.appcompat.R.id.buttonPanel)
                ?.defaultFocusHighlightEnabled = false
        }
    }

    private val noteText: String
        get() = args.note?.let { "\n\n$it" }.orEmpty()

    private fun createTrashDialog(trashFiles: FileItemSet, deleteFiles: FileItemSet): Dialog {
        val deletesAny = deleteFiles.isNotEmpty()
        val question = trashFiles.singleOrNull()
            ?.let { getString(R.string.lf_trash_move_message_format, it.name) }
            ?: getQuantityString(
                R.plurals.lf_trash_move_message_multiple_format, trashFiles.size, trashFiles.size
            )
        val detail = if (deletesAny) {
            getQuantityString(
                R.plurals.lf_trash_delete_rest_format, deleteFiles.size, deleteFiles.size
            )
        } else {
            getString(R.string.lf_trash_move_detail)
        }
        return MaterialAlertDialogBuilder(requireContext(), theme)
            .setMessage("$question$noteText\n\n$detail")
            .setPositiveButton(
                if (deletesAny) R.string.lf_trash_move_and_delete else R.string.lf_trash_move
            ) { _, _ ->
                listener.trashFiles(trashFiles)
                if (deletesAny) {
                    listener.deleteFiles(deleteFiles)
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .create()
            .apply {
                setOnShowListener {
                    if (deletesAny) {
                        getButton(AlertDialog.BUTTON_POSITIVE)
                            ?.setTextColor(context.getColor(R.color.lf_destructive))
                    }
                    focusOnFirstKey(getButton(AlertDialog.BUTTON_POSITIVE))
                }
            }
    }


    /** As in Explorer, Enter confirms: the first key press goes to this button, not Cancel. */
    private fun focusOnFirstKey(button: Button?) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            button?.isFocusedByDefault = true
        }
    }

    companion object {
        /** [permanently] deletes for good even what could go to the Trash. */
        fun show(
            files: FileItemSet,
            fragment: Fragment,
            note: String? = null,
            permanently: Boolean = false
        ) {
            ConfirmDeleteFilesDialogFragment().putArgs(Args(files, note, permanently))
                .show(fragment)
        }
    }

    @Parcelize
    class Args(
        val files: FileItemSet,
        val note: String? = null,
        val permanently: Boolean = false
    ) : ParcelableArgs

    interface Listener {
        fun deleteFiles(files: FileItemSet)
        fun trashFiles(files: FileItemSet)
    }
}
