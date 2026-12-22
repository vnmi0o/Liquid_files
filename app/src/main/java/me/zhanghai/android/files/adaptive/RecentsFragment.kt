/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.os.Bundle
import android.os.Environment
import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.appcompat.widget.PopupMenu
import android.widget.TextView
import androidx.core.view.isVisible
import coil.dispose
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import me.zhanghai.android.files.folderstyle.FolderStyles
import me.zhanghai.android.files.ui.GlassMenu
import me.zhanghai.android.files.ui.BounceOverscroll
import java8.nio.file.Path
import java8.nio.file.Paths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.google.android.material.color.MaterialColors
import me.zhanghai.android.files.R
import me.zhanghai.android.files.file.MimeType
import me.zhanghai.android.files.file.guessFromPath
import me.zhanghai.android.files.file.iconRes
import me.zhanghai.android.files.home.CategoryColors
import me.zhanghai.android.files.home.CategoryDividerDecoration
import me.zhanghai.android.files.home.loadMediaThumbnail
import me.zhanghai.android.files.file.loadFileItem
import me.zhanghai.android.files.navigation.NavigationFragment
import java.io.File

class RecentsFragment : Fragment() {
    private val viewModel: RecentsViewModel by viewModels()

    private lateinit var list: RecyclerView
    private lateinit var emptyText: TextView

    private val adapter = RecentsAdapter(
        onMode = { viewModel.setMode(it) },
        onSource = { viewModel.setSource(it) },
        onClick = { open(it) },
        onLongClick = { anchor, entry -> showMenu(anchor, entry) }
    )

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val content = inflater.inflate(R.layout.recents_fragment, container, false)
        return TabSearch.addButton(
            this, ScrollEdgeBlur.wrapTop(content, content.findViewById(R.id.recentsList)),
            MaterialColors.getColor(content, com.google.android.material.R.attr.colorSurface)
        )
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        list = view.findViewById(R.id.recentsList)
        emptyText = view.findViewById(R.id.recentsEmpty)
        list.layoutManager = LinearLayoutManager(requireContext())
        list.adapter = adapter
        list.addItemDecoration(CategoryDividerDecoration(requireContext()))
        BounceOverscroll.attach(list, followers = listOf(emptyText))
        viewModel.mode.observe(viewLifecycleOwner) { adapter.setMode(it) }
        viewModel.sources.observe(viewLifecycleOwner) { adapter.setSources(it) }
        // The rows' data is the same after a folder changes colour, so the diff would skip them.
        FolderStyles.liveData.observe(viewLifecycleOwner) {
            adapter.notifyItemRangeChanged(0, adapter.itemCount)
        }
        viewModel.entries.observe(viewLifecycleOwner) {
            adapter.submit(it)
            emptyText.isVisible = it.isEmpty()
        }
    }

    // Fragments hidden by the shell stay at CREATED, so this runs again whenever the tab is shown.
    override fun onResume() {
        super.onResume()

        viewModel.refresh()
    }

    private fun open(entry: RecentEntry) {
        if (entry.isDirectory) {
            openFolder(entry.path)
        } else {
            openFile(Paths.get(entry.path))
        }
    }

    // The folder may have gone since the list was built.
    private fun openFolder(path: String) {
        viewLifecycleOwner.lifecycleScope.launch {
            val isReadable = withContext(Dispatchers.IO) { File(path).list() != null }
            if (isReadable) {
                (requireActivity() as NavigationFragment.Listener).navigateTo(Paths.get(path))
            } else {
                viewModel.refresh()
            }
        }
    }

    private fun showMenu(anchor: View, entry: RecentEntry) {
        if (entry.isDirectory) {
            return
        }
        val parent = Paths.get(entry.path).parent ?: return
        val menu = PopupMenu(requireContext(), anchor).menu
        menu.add(R.string.shell_open_containing_folder)
        GlassMenu.show(anchor, menu) {
            (requireActivity() as NavigationFragment.Listener).navigateTo(parent)
        }
    }

    private fun openFile(path: Path) {
        viewLifecycleOwner.lifecycleScope.launch {
            val file = withContext(Dispatchers.IO) { runCatching { path.loadFileItem() }.getOrNull() }
            if (file != null) {
                (requireActivity() as ShellHost).openFile(file)
            }
        }
    }
}

internal class RecentsAdapter(
    private val showTitle: Boolean = true,
    private val onMode: ((RecentsMode) -> Unit)? = null,
    private val onSource: ((String?) -> Unit)? = null,
    private val onLongClick: ((View, RecentEntry) -> Unit)? = null,
    private val onClick: (RecentEntry) -> Unit
) :
    ListAdapter<RecentsAdapter.Row, RecyclerView.ViewHolder>(RowDiff) {

    private var mode = RecentsMode.ALL
    private var entries = emptyList<RecentEntry>()
    private var sources = RecentSources()

    fun setSources(sources: RecentSources) {
        this.sources = sources
        submit(entries)
    }

    fun setMode(mode: RecentsMode) {
        this.mode = mode
        submit(entries)
    }

    sealed class Row {
        data class Title(val mode: RecentsMode, val sources: RecentSources) : Row()
        data class Item(val entry: RecentEntry) : Row()
    }

    fun submit(entries: List<RecentEntry>) {
        this.entries = entries
        val items = entries.map { Row.Item(it) }
        submitList(if (showTitle) listOf(Row.Title(mode, sources)) + items else items)
    }

    override fun getItemViewType(position: Int): Int =
        if (getItem(position) is Row.Title) TYPE_TITLE else TYPE_ITEM

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_TITLE) {
            TitleHolder(inflater.inflate(R.layout.recents_title_item, parent, false))
        } else {
            ItemHolder(inflater.inflate(R.layout.recents_item, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = getItem(position)) {
            is Row.Title -> (holder as TitleHolder).bind(row, onMode, onSource)
            is Row.Item -> (holder as ItemHolder).bind(row.entry, onClick, onLongClick)
        }
    }

    private class TitleHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val buttons = mapOf(
            RecentsMode.ALL to view.findViewById<TextView>(R.id.recentsModeAll),
            RecentsMode.FOLDERS to view.findViewById<TextView>(R.id.recentsModeFolders),
            RecentsMode.FILES to view.findViewById<TextView>(R.id.recentsModeFiles)
        )

        private val sourceScroller = view.findViewById<View>(R.id.recentsSources)
        private val sourceList = view.findViewById<ViewGroup>(R.id.recentsSourceList)

        fun bind(row: Row.Title, onMode: ((RecentsMode) -> Unit)?, onSource: ((String?) -> Unit)?) {
            for ((buttonMode, button) in buttons) {
                showSelected(button, buttonMode == row.mode)
                button.setOnClickListener { onMode?.invoke(buttonMode) }
            }
            val choices = row.sources.choices
            sourceScroller.isVisible = choices.isNotEmpty()
            sourceList.removeAllViews()
            if (choices.isEmpty()) {
                return
            }
            val inflater = LayoutInflater.from(sourceList.context)
            for (source in listOf<RecentSource?>(null) + choices) {
                val chip = inflater.inflate(
                    R.layout.recents_source_chip, sourceList, false
                ) as TextView
                chip.text = source?.label
                    ?: sourceList.context.getString(R.string.recents_source_all)
                showSelected(chip, source?.packageName == row.sources.selected)
                chip.setOnClickListener { onSource?.invoke(source?.packageName) }
                sourceList.addView(chip)
            }
        }

        private fun showSelected(button: TextView, selected: Boolean) {
            button.isSelected = selected
            button.setTextColor(
                MaterialColors.getColor(
                    button,
                    if (selected) {
                        com.google.android.material.R.attr.colorOnSurface
                    } else {
                        android.R.attr.textColorSecondary
                    }
                )
            )
        }
    }

    private class ItemHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val icon: ImageView = view.findViewById(R.id.recentIcon)
        private val thumbnail: ImageView = view.findViewById(R.id.recentThumbnail)
        private val name: TextView = view.findViewById(R.id.recentName)
        private val subtitle: TextView = view.findViewById(R.id.recentSubtitle)

        fun bind(
            entry: RecentEntry,
            onClick: (RecentEntry) -> Unit,
            onLongClick: ((View, RecentEntry) -> Unit)?
        ) {
            val context = itemView.context
            @Suppress("DEPRECATION")
            val storageRoot = Environment.getExternalStorageDirectory().path
            val storageLabel = context.getString(R.string.shell_internal_storage)
            val isStorageRoot = entry.path == storageRoot
            name.text = if (isStorageRoot) storageLabel else RecentPaths.name(entry.path)
            val parent = if (isStorageRoot) {
                ""
            } else {
                RecentPaths.parentLabel(entry.path, storageRoot, storageLabel)
            }
            val time = DateUtils.getRelativeTimeSpanString(
                entry.lastActivityMillis, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS
            ).toString()
            subtitle.text = if (parent.isEmpty()) {
                time
            } else {
                context.getString(R.string.shell_recent_subtitle, parent, time)
            }
            val mimeType = if (entry.isDirectory) {
                MimeType.DIRECTORY
            } else {
                MimeType.guessFromPath(entry.path)
            }
            icon.setImageResource(mimeType.iconRes)
            // The same icons and colours as the Files list.
            val color = if (entry.isDirectory) {
                FolderStyles.iconColor(icon, entry.path)
            } else {
                CategoryColors.colorForMime(context, mimeType.value)
            }
            if (color != null) icon.setColorFilter(color) else icon.clearColorFilter()
            icon.isVisible = true
            thumbnail.clipToOutline = true
            if (entry.isDirectory) {
                thumbnail.dispose()
                thumbnail.isVisible = false
            } else {
                thumbnail.loadMediaThumbnail(entry.path, mimeType) { icon.isVisible = false }
            }
            itemView.setOnClickListener { onClick(entry) }
            if (onLongClick != null) {
                itemView.setOnLongClickListener {
                    onLongClick(itemView, entry)
                    true
                }
            } else {
                itemView.setOnLongClickListener(null)
                itemView.isLongClickable = false
            }
        }
    }

    private object RowDiff : DiffUtil.ItemCallback<Row>() {
        override fun areItemsTheSame(old: Row, new: Row): Boolean =
            old is Row.Title && new is Row.Title ||
                old is Row.Item && new is Row.Item && old.entry.path == new.entry.path

        override fun areContentsTheSame(old: Row, new: Row): Boolean = old == new

        // Keeps the title's views, and with them how far its apps are scrolled.
        override fun getChangePayload(oldItem: Row, newItem: Row): Any? =
            if (newItem is Row.Title) Unit else null
    }

    private companion object {
        const val TYPE_TITLE = 0
        const val TYPE_ITEM = 1
    }
}
