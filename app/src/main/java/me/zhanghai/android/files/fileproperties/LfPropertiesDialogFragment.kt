/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.fileproperties

import android.app.Dialog
import android.os.Bundle
import android.text.format.DateUtils
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import coil.load
import coil.size.Precision
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.parcelize.Parcelize
import me.zhanghai.android.files.R
import me.zhanghai.android.files.app.clipboardManager
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.file.asFileSize
import me.zhanghai.android.files.file.formatLong
import me.zhanghai.android.files.file.iconRes
import me.zhanghai.android.files.filelist.getDisplayName
import me.zhanghai.android.files.filelist.getMimeTypeName
import me.zhanghai.android.files.filelist.supportsThumbnail
import me.zhanghai.android.files.filelist.toCopyablePath
import me.zhanghai.android.files.folderstyle.FolderStyles
import me.zhanghai.android.files.home.CategoryColors
import me.zhanghai.android.files.util.ParcelableArgs
import me.zhanghai.android.files.util.args
import me.zhanghai.android.files.util.copyText
import me.zhanghai.android.files.util.getColorByAttr
import me.zhanghai.android.files.util.layoutInflater
import me.zhanghai.android.files.util.putArgs
import me.zhanghai.android.files.util.show
import me.zhanghai.android.files.util.viewModels

/**
 * A file's properties on one page. Permissions, checksums and the rest of what a picture says about
 * itself stay in the tabbed [FilePropertiesDialogFragment] behind "More".
 */
class LfPropertiesDialogFragment : AppCompatDialogFragment() {
    private val args by args<Args>()

    private val viewModel by viewModels { { LfPropertiesViewModel(args.file) } }

    private lateinit var rows: LinearLayout
    private lateinit var details: LinearLayout

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val builder = MaterialAlertDialogBuilder(requireContext(), theme)
        val view = builder.context.layoutInflater.inflate(R.layout.lf_properties_dialog, null)
        bind(view)
        return builder
            .setView(view)
            .setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(R.string.file_list_action_copy_path) { _, _ ->
                copy(args.file.path.toCopyablePath())
            }
            .setNeutralButton(R.string.lf_properties_more) { _, _ ->
                FilePropertiesDialogFragment.show(args.file, requireParentFragment())
            }
            .create()
    }

    private fun bind(view: View) {
        val file = args.file
        val context = view.context
        rows = view.findViewById(R.id.propertiesRows)
        details = view.findViewById(R.id.propertiesDetails)
        view.findViewById<TextView>(R.id.propertiesName).text =
            file.path.getDisplayName(context)
        view.findViewById<TextView>(R.id.propertiesKind).text = file.getMimeTypeName(context)
        val icon = view.findViewById<ImageView>(R.id.propertiesIcon)
        icon.setImageResource(file.mimeType.iconRes)
        icon.setColorFilter(
            CategoryColors.colorForMime(context, file.mimeType.value)
                ?: context.getColorByAttr(androidx.appcompat.R.attr.colorPrimary)
        )
        if (file.attributes.isDirectory) {
            // The same folder, with the same colour and icon, as in the list.
            icon.setImageResource(R.drawable.file_directory_thumbnail)
            FolderStyles.applyTo(icon, file.path)
        }
        view.findViewById<View>(R.id.propertiesTile).clipToOutline = true
        if (!file.attributes.isDirectory && file.supportsThumbnail) {
            view.findViewById<ImageView>(R.id.propertiesThumbnail)
                .load(file.path to file.attributes) {
                    precision(Precision.INEXACT)
                    listener(onSuccess = { _, _ -> icon.isVisible = false })
                }
        }

        val path = file.path.toCopyablePath()
        row(rows, R.string.lf_properties_where).apply {
            // A content URI has no parent folder to cut it down to.
            text = if (path.startsWith("content:")) {
                path
            } else {
                path.substringBeforeLast('/').ifEmpty { "/" }
            }
            (parent as View).setOnClickListener { copy(path) }
        }
        val size = row(rows, R.string.file_properties_basic_size)
        if (file.attributes.isDirectory) {
            val contents = row(rows, R.string.file_properties_basic_contents)
            // The dialog has no view lifecycle of its own.
            viewModel.contents.observe(this) {
                size.text = sizeText(it.contents.size)
                val text = contentsText(it.contents)
                contents.text = when {
                    !it.isComplete -> getString(R.string.lf_properties_counting, text)
                    text.isEmpty() -> getString(R.string.empty)
                    else -> text
                }
            }
        } else {
            size.text = sizeText(file.attributes.size())
        }
        row(rows, R.string.file_properties_basic_last_modification_time).text =
            file.attributes.lastModifiedTime().toInstant().formatLong()
        file.symbolicLinkTarget?.let {
            row(rows, R.string.file_properties_basic_symbolic_link_target).text = it
        }

        viewModel.image?.observe(this) { stateful ->
            val info = stateful.value ?: return@observe
            details.removeAllViews()
            info.dimensions?.let { dimensions(it.width, it.height) }
            info.exifInfo?.dateTimeOriginal?.let {
                detail(R.string.lf_properties_taken, it.formatLong())
            }
            info.exifInfo?.model?.let { detail(R.string.file_properties_image_equipment, it) }
        }
        viewModel.video?.observe(this) { stateful ->
            val info = stateful.value ?: return@observe
            details.removeAllViews()
            info.dimensions?.let { dimensions(it.width, it.height) }
            info.duration?.let { duration(it.seconds) }
            info.date?.let { detail(R.string.lf_properties_taken, it.formatLong()) }
        }
        viewModel.audio?.observe(this) { stateful ->
            val info = stateful.value ?: return@observe
            details.removeAllViews()
            info.duration?.let { duration(it.seconds) }
            info.artist?.let { detail(R.string.file_properties_audio_artist, it) }
            info.album?.let { detail(R.string.file_properties_audio_album, it) }
        }
        viewModel.apk?.observe(this) { stateful ->
            val info = stateful.value ?: return@observe
            details.removeAllViews()
            info.packageInfo.versionName?.let {
                detail(R.string.file_properties_apk_version, it)
            }
            detail(R.string.file_properties_apk_package_name, info.packageInfo.packageName)
        }
    }

    private fun sizeText(bytes: Long): String {
        val context = requireContext()
        val size = bytes.asFileSize()
        return if (size.isHumanReadableInBytes) {
            size.formatInBytes(context)
        } else {
            getString(
                R.string.file_properties_basic_size_with_human_readable_format,
                size.formatHumanReadable(context), size.formatInBytes(context)
            )
        }
    }

    private fun contentsText(contents: FolderContents): String {
        val folders = contents.folderCount
        val files = contents.fileCount
        return listOfNotNull(
            if (folders > 0) {
                resources.getQuantityString(
                    R.plurals.file_list_subtitle_directory_count_format, folders, folders
                )
            } else {
                null
            },
            if (files > 0) {
                resources.getQuantityString(
                    R.plurals.file_list_subtitle_file_count_format, files, files
                )
            } else {
                null
            }
        ).joinToString(getString(R.string.file_list_subtitle_separator))
    }

    private fun dimensions(width: Int, height: Int) {
        detail(
            R.string.file_properties_media_dimensions,
            getString(R.string.file_properties_media_dimensions_format, width, height)
        )
    }

    private fun duration(seconds: Long) {
        detail(R.string.file_properties_media_duration, DateUtils.formatElapsedTime(seconds))
    }

    private fun detail(@StringRes label: Int, value: String) {
        details.isVisible = true
        row(details, label).text = value
    }

    /** Adds a row to [card] and returns where its value goes. */
    private fun row(card: LinearLayout, @StringRes label: Int): TextView {
        val row = card.context.layoutInflater.inflate(R.layout.lf_properties_row, card, false)
        row.findViewById<TextView>(R.id.propertyLabel).setText(label)
        card.addView(row)
        return row.findViewById(R.id.propertyValue)
    }

    private fun copy(text: String) {
        clipboardManager.copyText(text, requireContext())
    }

    companion object {
        fun show(file: FileItem, fragment: Fragment) {
            LfPropertiesDialogFragment().putArgs(Args(file)).show(fragment)
        }
    }

    @Parcelize
    class Args(val file: FileItem) : ParcelableArgs
}
