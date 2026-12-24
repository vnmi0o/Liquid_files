/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.trash

import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.color.MaterialColors
import java.io.File
import me.zhanghai.android.files.R
import me.zhanghai.android.files.file.MimeType
import me.zhanghai.android.files.file.asFileSize
import me.zhanghai.android.files.file.guessFromPath
import me.zhanghai.android.files.file.iconRes
import me.zhanghai.android.files.folderstyle.FolderStyles

/** What tells one trashed item from another. */
val TrashEntry.key: String
    get() = "$volume\u0000$id\u0000$name"

class TrashAdapter(
    private val onClick: (View, TrashEntry) -> Unit,
    private val onLongClick: (TrashEntry) -> Unit
) : ListAdapter<TrashEntry, TrashAdapter.ViewHolder>(EntryDiff) {
    class ViewHolder(view: View) : RecyclerView.ViewHolder(view)

    var selection: Set<String> = emptySet()
        set(value) {
            if (field != value) {
                field = value
                // With a payload, so that rows do not flash.
                notifyItemRangeChanged(0, itemCount, Unit)
            }
        }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder =
        ViewHolder(
            LayoutInflater.from(parent.context).inflate(R.layout.recents_item, parent, false)
        )

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val entry = getItem(position)
        val view = holder.itemView
        val context = view.context
        val mimeType =
            if (entry.isDirectory) MimeType.DIRECTORY else MimeType.guessFromPath(entry.name)
        bindIcon(view.findViewById(R.id.recentIcon), entry, mimeType)
        view.findViewById<View>(R.id.recentThumbnail).isVisible = false
        view.findViewById<TextView>(R.id.recentName).text = entry.name
        val folder = when (val path = entry.originalPath) {
            null -> context.getString(R.string.lf_trash_unknown_folder)
            else -> path.substringBeforeLast('/', "")
                .ifEmpty { context.getString(R.string.lf_trash_top_folder) }
        }
        val now = System.currentTimeMillis()
        val deleted = if (now - entry.deletedMillis < DateUtils.MINUTE_IN_MILLIS) {
            context.getString(R.string.lf_trash_deleted_just_now)
        } else {
            context.getString(
                R.string.lf_trash_deleted_format,
                DateUtils.getRelativeTimeSpanString(
                    entry.deletedMillis, now, DateUtils.MINUTE_IN_MILLIS
                )
            )
        }
        val parts = if (entry.isDirectory) {
            listOf(deleted, folder)
        } else {
            listOf(deleted, entry.size.asFileSize().formatHumanReadable(context), folder)
        }
        view.findViewById<TextView>(R.id.recentSubtitle).text = parts.joinToString(" \u00B7 ")
        view.setOnClickListener { onClick(it, entry) }
        view.setOnLongClickListener {
            onLongClick(entry)
            true
        }
        val selected = entry.key in selection
        view.isSelected = selected
        view.findViewById<View>(R.id.recentCheck).isVisible = selected
        if (selected) {
            val accent = MaterialColors.getColor(view, androidx.appcompat.R.attr.colorPrimary)
            view.setBackgroundColor(ColorUtils.setAlphaComponent(accent, 0x29))
        } else {
            view.background = null
        }
    }

    /** A trashed folder keeps the icon and colour chosen for it. */
    private fun bindIcon(view: ImageView, entry: TrashEntry, mimeType: MimeType) {
        val path = entry.originalPath?.takeIf { entry.isDirectory }
            ?.let { File(entry.volume, it).path }
        val icon = path?.let { FolderStyles.iconOf(it) }
        view.setImageResource(icon?.iconRes ?: mimeType.iconRes)
        val color = path?.let { FolderStyles.colorOf(it) }?.argb
            ?: icon?.let { MaterialColors.getColor(view, androidx.appcompat.R.attr.colorPrimary) }
        if (color != null) {
            view.setColorFilter(color)
        } else {
            view.clearColorFilter()
        }
    }

    private object EntryDiff : DiffUtil.ItemCallback<TrashEntry>() {
        override fun areItemsTheSame(old: TrashEntry, new: TrashEntry): Boolean =
            old.volume == new.volume && old.id == new.id && old.name == new.name

        override fun areContentsTheSame(old: TrashEntry, new: TrashEntry): Boolean = old == new
    }
}
