/*
 * Copyright (c) 2022 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.app.Dialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.EditText
import androidx.annotation.StringRes
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.textfield.TextInputLayout
import java8.nio.file.Path
import java8.nio.file.Paths
import kotlinx.parcelize.Parcelize
import kotlinx.parcelize.WriteWith
import me.zhanghai.android.files.R
import me.zhanghai.android.files.databinding.NameDialogNameIncludeBinding
import me.zhanghai.android.files.provider.linux.isLinuxPath
import me.zhanghai.android.files.util.ParcelableArgs
import me.zhanghai.android.files.util.ParcelableParceler
import me.zhanghai.android.files.util.args
import me.zhanghai.android.files.util.putArgs
import me.zhanghai.android.files.util.show

class NavigateToPathDialogFragment : PathDialogFragment() {
    private val args by args<Args>()

    override val listener: Listener
        get() = super.listener as Listener

    @StringRes
    override val titleRes: Int = R.string.file_list_navigate_to_title

    override val initialName: String?
        get() = args.path.toUserFriendlyString()

    private var suggestions: PathSuggestions? = null

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog =
        super.onCreateDialog(savedInstanceState).also { dialog ->
            suggestions = PathSuggestions(
                lifecycleScope, binding.root, binding.nameEdit, initialName,
                args.path.takeIf { it.isLinuxPath }?.toString()
            ) {
                listener.navigateTo(Paths.get(it))
                dismiss()
            }
            PathSuggestions.resizeWithKeyboard(dialog)
        }

    override fun onInflateBinding(inflater: LayoutInflater): NameDialogFragment.Binding =
        SuggestionsBinding.inflate(inflater)

    // A typed folder name stands for its best match; typed paths are used as they are.
    override val name: String
        get() {
            val typed = super.name
            return suggestions?.resolve(typed) ?: typed
        }

    override fun onOk(path: Path) {
        listener.navigateTo(path)
    }

    companion object {
        fun show(path: Path, fragment: Fragment) {
            NavigateToPathDialogFragment().putArgs(Args(path)).show(fragment)
        }
    }

    @Parcelize
    class Args(val path: @WriteWith<ParcelableParceler> Path) : ParcelableArgs

    interface Listener : NameDialogFragment.Listener {
        fun navigateTo(path: Path)
    }

    private class SuggestionsBinding private constructor(
        root: View,
        nameLayout: TextInputLayout,
        nameEdit: EditText
    ) : NameDialogFragment.Binding(root, nameLayout, nameEdit) {
        companion object {
            fun inflate(inflater: LayoutInflater): SuggestionsBinding {
                val root = inflater.inflate(R.layout.lf_navigate_to_dialog, null)
                val name = NameDialogNameIncludeBinding.bind(root)
                return SuggestionsBinding(root, name.nameLayout, name.nameEdit)
            }
        }
    }
}
