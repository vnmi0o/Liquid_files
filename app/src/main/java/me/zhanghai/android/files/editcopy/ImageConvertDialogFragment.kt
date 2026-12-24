/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.editcopy

import android.app.Dialog
import android.os.Build
import android.os.Bundle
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
import me.zhanghai.android.files.databinding.EditCopyImageDialogBinding
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.util.ParcelableArgs
import me.zhanghai.android.files.util.ParcelableListParceler
import me.zhanghai.android.files.util.args
import me.zhanghai.android.files.util.layoutInflater
import me.zhanghai.android.files.util.putArgs
import me.zhanghai.android.files.util.show
import me.zhanghai.android.files.util.showToast
import kotlin.math.roundToInt

/** Resizes and converts pictures into new files beside them. */
class ImageConvertDialogFragment : AppCompatDialogFragment() {
    private val args by args<Args>()

    private val viewModel by viewModels<ImageConvertViewModel>()

    private lateinit var binding: EditCopyImageDialogBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        viewModel.state.observe(this) { render(it) }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog =
        MaterialAlertDialogBuilder(requireContext(), theme)
            .setTitle(R.string.edit_copy_image_title)
            .apply {
                binding = EditCopyImageDialogBinding.inflate(context.layoutInflater)
                binding.formatGroup.setOnCheckedStateChangeListener { _, _ -> updateQuality() }
                binding.qualitySlider.addOnChangeListener { _, _, _ -> updateQuality() }
                setView(binding.root)
            }
            .setPositiveButton(R.string.edit_copy_image_convert, null)
            .setNegativeButton(android.R.string.cancel, null)
            .create()
            .apply { setCanceledOnTouchOutside(false) }

    override fun onStart() {
        super.onStart()

        // Set here so that the buttons don't close the dialog by themselves.
        val dialog = requireDialog() as AlertDialog
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { convert() }
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener {
            viewModel.cancel()
            dismiss()
        }
        updateQuality()
    }

    private val format: ImageFormat?
        get() = when (binding.formatGroup.checkedChipId) {
            R.id.formatJpegChip -> ImageFormat.JPEG
            R.id.formatPngChip -> ImageFormat.PNG
            R.id.formatWebpChip -> ImageFormat.WEBP
            else -> null
        }

    private val maxSide: Int
        get() = when (binding.sizeGroup.checkedChipId) {
            R.id.size4096Chip -> 4096
            R.id.size2048Chip -> 2048
            R.id.size1280Chip -> 1280
            R.id.size640Chip -> 640
            else -> 0
        }

    private fun updateQuality() {
        val quality = binding.qualitySlider.value.roundToInt()
        binding.qualityText.text = getString(R.string.edit_copy_image_quality_format, quality)
        binding.qualitySlider.contentDescription = binding.qualityText.text
        binding.qualityLayout.isGone = format == ImageFormat.PNG
    }

    private fun convert() {
        val options = ImageConvertOptions(
            format, maxSide, binding.qualitySlider.value.roundToInt()
        )
        viewModel.convert(args.paths, options)
    }

    private fun render(state: ImageConvertState) {
        val dialog = requireDialog() as AlertDialog
        val positiveButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        val negativeButton = dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
        binding.formLayout.isVisible = state is ImageConvertState.Idle
        binding.progressBar.isVisible = state is ImageConvertState.Running
        binding.statusText.isGone = state is ImageConvertState.Idle
        positiveButton.isVisible = state is ImageConvertState.Idle
        isCancelable = state !is ImageConvertState.Running
        when (state) {
            ImageConvertState.Idle -> {}
            is ImageConvertState.Running -> {
                binding.progressBar.max = state.total
                binding.progressBar.progress = state.current - 1
                binding.statusText.text = getString(
                    R.string.edit_copy_image_progress_format, state.current, state.total
                )
            }
            is ImageConvertState.Done -> {
                val keptSize = describeKeptSize(state)
                if (state.failed.isEmpty() && keptSize == null) {
                    requireContext().showToast(describeSaved(state))
                    dismiss()
                } else {
                    val saved = if (state.failed.isEmpty()) {
                        describeSaved(state)
                    } else {
                        getString(
                            R.string.edit_copy_image_failed_format, state.saved.size,
                            state.saved.size + state.failed.size, state.failed.joinToString("\n")
                        )
                    }
                    binding.statusText.text = listOfNotNull(saved, keptSize).joinToString("\n\n")
                    negativeButton.setText(R.string.close)
                }
            }
        }
    }

    private fun describeSaved(state: ImageConvertState.Done): String =
        state.saved.singleOrNull()?.let {
            getString(
                R.string.edit_copy_image_saved_size_format, it.path.fileName.toString(), it.width,
                it.height
            )
        } ?: resources.getQuantityString(
            R.plurals.edit_copy_image_saved_format, state.saved.size, state.saved.size
        )

    /** Without this, choosing a size that is no smaller looks as if it did nothing. */
    private fun describeKeptSize(state: ImageConvertState.Done): String? {
        val count = state.saved.count { it.isSizeKept }
        return if (count == 0) {
            null
        } else {
            resources.getQuantityString(
                R.plurals.edit_copy_image_kept_size_format, count, count, state.maxSide
            )
        }
    }

    companion object {
        // The paths travel in the arguments of the dialog, which have a size limit.
        private const val MAX_FILES = 500

        private val MIME_TYPES = setOf(
            "image/jpeg", "image/png", "image/webp", "image/bmp", "image/x-ms-bmp"
        ) + (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            setOf("image/heic", "image/heif")
        } else {
            emptySet()
        }) + (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            setOf("image/avif")
        } else {
            emptySet()
        })

        fun isApplicable(files: Collection<FileItem>): Boolean =
            files.size in 1..MAX_FILES &&
                files.all { it.canSaveCopyBeside && it.mimeType.value in MIME_TYPES }

        fun show(paths: List<Path>, fragment: Fragment) {
            ImageConvertDialogFragment().putArgs(Args(paths)).show(fragment)
        }
    }

    @Parcelize
    class Args(val paths: @WriteWith<ParcelableListParceler> List<Path>) : ParcelableArgs
}
