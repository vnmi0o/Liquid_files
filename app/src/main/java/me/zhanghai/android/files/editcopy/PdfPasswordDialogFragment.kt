/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.editcopy

import android.app.Dialog
import android.os.Bundle
import android.view.WindowManager
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java8.nio.file.Path
import kotlinx.parcelize.Parcelize
import kotlinx.parcelize.WriteWith
import me.zhanghai.android.files.R
import me.zhanghai.android.files.databinding.EditCopyPdfDialogBinding
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.util.ParcelableArgs
import me.zhanghai.android.files.util.ParcelableParceler
import me.zhanghai.android.files.util.args
import me.zhanghai.android.files.util.hideTextInputLayoutErrorOnTextChange
import me.zhanghai.android.files.util.layoutInflater
import me.zhanghai.android.files.util.putArgs
import me.zhanghai.android.files.util.setOnEditorConfirmActionListener
import me.zhanghai.android.files.util.show
import me.zhanghai.android.files.util.showToast

/** Saves a copy of a PDF with a password added, or with its protection removed. */
class PdfPasswordDialogFragment : AppCompatDialogFragment() {
    private val args by args<Args>()

    private val viewModel by viewModels<PdfPasswordViewModel>()

    private lateinit var binding: EditCopyPdfDialogBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        viewModel.inspect(args.path)
        viewModel.state.observe(this) { render(it) }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog =
        MaterialAlertDialogBuilder(requireContext(), theme)
            .setTitle(R.string.edit_copy_pdf_title)
            .apply {
                binding = EditCopyPdfDialogBinding.inflate(context.layoutInflater)
                binding.passwordEdit.hideTextInputLayoutErrorOnTextChange(binding.passwordLayout)
                binding.confirmEdit.hideTextInputLayoutErrorOnTextChange(binding.confirmLayout)
                binding.passwordEdit.setOnEditorConfirmActionListener {
                    if (binding.confirmLayout.isVisible) {
                        binding.confirmEdit.requestFocus()
                    } else {
                        save()
                    }
                }
                binding.confirmEdit.setOnEditorConfirmActionListener { save() }
                setView(binding.root)
            }
            .setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(android.R.string.cancel, null)
            .create()
            .apply {
                setCanceledOnTouchOutside(false)
                window!!.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            }

    override fun onStart() {
        super.onStart()

        // Set here so that the buttons don't close the dialog by themselves.
        val dialog = requireDialog() as AlertDialog
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { save() }
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener {
            viewModel.cancel()
            dismiss()
        }
    }

    private fun save() {
        val protection = (viewModel.state.value as? PdfPasswordState.Form)?.protection ?: return
        val password = binding.passwordEdit.text!!.toString()
        if (password.isEmpty() && protection != PdfProtection.ENCRYPTED_OPEN) {
            binding.passwordLayout.error = getString(R.string.edit_copy_pdf_error_empty)
            return
        }
        if (protection == PdfProtection.NONE &&
            password != binding.confirmEdit.text!!.toString()) {
            binding.confirmLayout.error = getString(R.string.edit_copy_pdf_error_mismatch)
            return
        }
        viewModel.save(args.path, password)
    }

    private fun render(state: PdfPasswordState) {
        val dialog = requireDialog() as AlertDialog
        val positiveButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        val negativeButton = dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
        val isBusy = state is PdfPasswordState.Checking || state is PdfPasswordState.Running
        binding.progressBar.isVisible = isBusy
        positiveButton.isVisible = state is PdfPasswordState.Form
        // While a file is written, only the button cancels.
        isCancelable = state !is PdfPasswordState.Running
        val protection = (state as? PdfPasswordState.Form)?.protection
        binding.passwordLayout.isVisible =
            protection != null && protection != PdfProtection.ENCRYPTED_OPEN
        binding.confirmLayout.isVisible = protection == PdfProtection.NONE
        when (state) {
            PdfPasswordState.Checking -> setMessage(getString(R.string.edit_copy_pdf_checking))
            is PdfPasswordState.Running -> setMessage(getString(R.string.edit_copy_pdf_saving))
            is PdfPasswordState.Form -> {
                setMessage(
                    getString(
                        when (state.protection) {
                            PdfProtection.NONE -> R.string.edit_copy_pdf_message_add
                            PdfProtection.PASSWORD -> R.string.edit_copy_pdf_message_remove
                            PdfProtection.RESTRICTED ->
                                R.string.edit_copy_pdf_message_restricted
                            PdfProtection.ENCRYPTED_OPEN -> R.string.edit_copy_pdf_message_open
                        }
                    )
                )
                positiveButton.setText(
                    if (state.protection == PdfProtection.NONE) {
                        R.string.edit_copy_pdf_add
                    } else {
                        R.string.edit_copy_pdf_remove
                    }
                )
                binding.passwordLayout.error = state.errorRes?.let { getString(it) }
                // The field is gone while there is nothing to type into it.
                binding.passwordEdit.requestFocus()
                // What was wrong is replaced by what is typed next.
                if (state.errorRes != null) {
                    binding.passwordEdit.selectAll()
                }
            }
            is PdfPasswordState.Done -> {
                requireContext()
                    .showToast(getString(R.string.edit_copy_saved_format, state.name))
                dismiss()
            }
            is PdfPasswordState.Failed -> {
                val message = getString(R.string.edit_copy_pdf_error_failed)
                setMessage(state.message?.let { "$message\n$it" } ?: message)
                negativeButton.setText(R.string.close)
            }
        }
        binding.messageText.isGone = binding.messageText.text.isEmpty()
    }

    private fun setMessage(message: String) {
        binding.messageText.text = message
    }

    companion object {
        fun isApplicable(files: Collection<FileItem>): Boolean {
            val file = files.singleOrNull() ?: return false
            return file.canSaveCopyBeside && file.mimeType.value == "application/pdf"
        }

        fun show(path: Path, fragment: Fragment) {
            PdfPasswordDialogFragment().putArgs(Args(path)).show(fragment)
        }
    }

    @Parcelize
    class Args(val path: @WriteWith<ParcelableParceler> Path) : ParcelableArgs
}
