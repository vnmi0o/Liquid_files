/*
 * Copyright (c) 2019 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.viewer.image

import android.app.Dialog
import android.os.Bundle
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.fragment.app.Fragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java8.nio.file.Path
import kotlinx.parcelize.Parcelize
import kotlinx.parcelize.WriteWith
import me.zhanghai.android.files.trash.TrashManager
import me.zhanghai.android.files.R
import me.zhanghai.android.files.util.ParcelableArgs
import me.zhanghai.android.files.util.ParcelableParceler
import me.zhanghai.android.files.util.args
import me.zhanghai.android.files.util.putArgs
import me.zhanghai.android.files.util.show

class ConfirmDeleteDialogFragment : AppCompatDialogFragment() {
    private val args by args<Args>()

    private val listener: Listener
        get() = requireParentFragment() as Listener

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val canTrash = TrashManager.canTrash(args.path)
        val message = if (canTrash) {
            val question =
                getString(R.string.lf_trash_move_message_format, args.path.fileName.toString())
            "$question\n\n${getString(R.string.lf_trash_move_detail)}"
        } else {
            val question =
                getString(R.string.image_viewer_delete_message_format, args.path.fileName)
            if (TrashManager.isEnabled) {
                "$question\n\n${getString(R.string.lf_trash_delete_unavailable)}"
            } else {
                question
            }
        }
        return MaterialAlertDialogBuilder(requireContext(), theme)
            .setMessage(message)
            .setPositiveButton(if (canTrash) R.string.lf_trash_move else R.string.delete) { _, _ ->
                listener.delete(args.path)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .create()
            .apply {
                if (!canTrash) {
                    setOnShowListener {
                        getButton(AlertDialog.BUTTON_POSITIVE)
                            ?.setTextColor(context.getColor(R.color.lf_viewer_destructive))
                    }
                }
            }
    }

    companion object {
        fun show(path: Path, fragment: Fragment) {
            ConfirmDeleteDialogFragment().putArgs(Args(path)).show(fragment)
        }
    }

    @Parcelize
    class Args(val path: @WriteWith<ParcelableParceler> Path) : ParcelableArgs

    interface Listener {
        fun delete(path: Path)
    }
}
