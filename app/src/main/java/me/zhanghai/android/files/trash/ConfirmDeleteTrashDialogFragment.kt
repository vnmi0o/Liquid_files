/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.trash

import android.app.Dialog
import android.os.Bundle
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.activityViewModels
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import me.zhanghai.android.files.R
import me.zhanghai.android.files.compat.getColorCompat
import me.zhanghai.android.files.util.getQuantityString

class ConfirmDeleteTrashDialogFragment : AppCompatDialogFragment() {
    private val viewModel: TrashViewModel by activityViewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // After a process restart nobody knows any more what this was about.
        if (viewModel.entriesToDelete.isEmpty()) {
            dismissAllowingStateLoss()
        }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val entries = viewModel.entriesToDelete
        val message = entries.singleOrNull()
            ?.let { getString(R.string.lf_trash_delete_message_format, it.name) }
            ?: getQuantityString(
                R.plurals.lf_trash_delete_message_multiple_format, entries.size, entries.size
            )
        return MaterialAlertDialogBuilder(requireContext(), theme)
            .setMessage(message)
            .setPositiveButton(R.string.lf_trash_delete_permanently) { _, _ ->
                viewModel.entriesToDelete = emptyList()
                if (entries.isNotEmpty()) {
                    TrashManager.deletePermanently(entries)
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .create()
            .apply {
                setOnShowListener {
                    getButton(AlertDialog.BUTTON_POSITIVE)
                        ?.setTextColor(context.getColorCompat(R.color.lf_destructive))
                }
            }
    }

    companion object {
        fun show(fragmentManager: FragmentManager) {
            ConfirmDeleteTrashDialogFragment()
                .show(fragmentManager, ConfirmDeleteTrashDialogFragment::class.java.name)
        }
    }
}
