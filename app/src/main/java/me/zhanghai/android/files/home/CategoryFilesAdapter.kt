/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import android.os.Environment
import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import me.zhanghai.android.files.R
import me.zhanghai.android.files.adaptive.MediaFileRow
import me.zhanghai.android.files.adaptive.RecentPaths
import me.zhanghai.android.files.file.MimeType
import me.zhanghai.android.files.file.asFileSize
import me.zhanghai.android.files.file.guessFromPath
import me.zhanghai.android.files.file.iconRes
import me.zhanghai.android.files.file.isVideo

internal sealed class CategoryItem {
    data class Month(val label: String) : CategoryItem()
    data class Entry(val file: MediaFileRow) : CategoryItem()
}

/** Thumbnail cells with month headers when [isGrid], otherwise rows like the Files list. */
internal class CategoryFilesAdapter(
    private val category: StorageCategory,
    private val isGrid: Boolean,
    private val onClick: (MediaFileRow) -> Unit,
    private val onLongClick: (View, MediaFileRow) -> Unit
) : ListAdapter<CategoryItem, RecyclerView.ViewHolder>(ItemDiff) {

    override fun getItemViewType(position: Int): Int =
        when {
            getItem(position) is CategoryItem.Month -> TYPE_MONTH
            isGrid -> TYPE_CELL
            else -> TYPE_ROW
        }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val layout = when (viewType) {
            TYPE_MONTH -> R.layout.category_month_header
            TYPE_CELL -> R.layout.category_media_item
            else -> R.layout.recents_item
        }
        val view = LayoutInflater.from(parent.context).inflate(layout, parent, false)
        return object : RecyclerView.ViewHolder(view) {}
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val view = holder.itemView
        when (val item = getItem(position)) {
            is CategoryItem.Month -> (view as TextView).text = item.label
            is CategoryItem.Entry -> {
                if (isGrid) bindCell(view, item.file) else bindRow(view, item.file)
                view.setOnClickListener { onClick(item.file) }
                view.setOnLongClickListener {
                    onLongClick(view, item.file)
                    true
                }
            }
        }
    }

    private fun bindCell(view: View, file: MediaFileRow) {
        val mimeType = MimeType.guessFromPath(file.path)
        view.clipToOutline = true
        bindIcon(view.findViewById(R.id.mediaIcon), mimeType)
        view.findViewById<ImageView>(R.id.mediaThumbnail).loadMediaThumbnail(file.path, mimeType)
        val duration = if (file.durationMillis > 0) {
            DateUtils.formatElapsedTime(file.durationMillis / 1000)
        } else {
            ""
        }
        val badge = view.findViewById<TextView>(R.id.mediaBadge)
        badge.isVisible = mimeType.isVideo
        badge.text = "\u25B6 $duration".trim()
        val name = RecentPaths.name(file.path)
        view.contentDescription =
            if (mimeType.isVideo && duration.isNotEmpty()) "$name, $duration" else name
    }

    private fun bindRow(view: View, file: MediaFileRow) {
        val context = view.context
        @Suppress("DEPRECATION")
        val storageRoot = Environment.getExternalStorageDirectory().path
        val folder = RecentPaths.parentLabel(
            file.path, storageRoot, context.getString(R.string.shell_internal_storage)
        )
        view.findViewById<TextView>(R.id.recentName).text = RecentPaths.name(file.path)
        view.findViewById<TextView>(R.id.recentSubtitle).text = context.getString(
            R.string.shell_recent_subtitle, folder,
            file.sizeBytes.asFileSize().formatHumanReadable(context)
        )
        val mimeType = MimeType.guessFromPath(file.path)
        val icon = view.findViewById<ImageView>(R.id.recentIcon)
        bindIcon(icon, mimeType)
        icon.isVisible = true
        view.findViewById<ImageView>(R.id.recentThumbnail).apply {
            clipToOutline = true
            loadMediaThumbnail(file.path, mimeType) { icon.isVisible = false }
        }
    }

    private fun bindIcon(icon: ImageView, mimeType: MimeType) {
        icon.setImageResource(mimeType.iconRes)
        icon.setColorFilter(ContextCompat.getColor(icon.context, CategoryColors.colorRes(category)))
    }

    private object ItemDiff : DiffUtil.ItemCallback<CategoryItem>() {
        override fun areItemsTheSame(old: CategoryItem, new: CategoryItem): Boolean =
            if (old is CategoryItem.Entry && new is CategoryItem.Entry) {
                old.file.path == new.file.path
            } else {
                old == new
            }

        override fun areContentsTheSame(old: CategoryItem, new: CategoryItem): Boolean = old == new
    }

    companion object {
        const val TYPE_MONTH = 0
        private const val TYPE_CELL = 1
        private const val TYPE_ROW = 2
    }
}
