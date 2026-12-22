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
import androidx.core.content.ContextCompat
import androidx.core.view.children
import androidx.core.view.doOnPreDraw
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

    private var shownState: RecentsState? = null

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
        // Switching swaps the rows at once; staggered removes and moves would only delay it.
        list.itemAnimator = null
        list.addItemDecoration(CategoryDividerDecoration(requireContext()))
        BounceOverscroll.attach(list, followers = listOf(emptyText))
        // The rows' data is the same after a folder changes colour, so the diff would skip them.
        FolderStyles.liveData.observe(viewLifecycleOwner) {
            adapter.notifyItemRangeChanged(0, adapter.itemCount)
        }
        viewModel.state.observe(viewLifecycleOwner) { show(it) }
    }

    private fun show(state: RecentsState) {
        val isSwitch = shownState?.let {
            it.mode != state.mode || it.sources.selected != state.sources.selected
        } == true
        shownState = state
        adapter.submit(state) {
            emptyText.isVisible = state.isLoaded && state.entries.isEmpty()
            if (isSwitch) {
                fadeInRows()
            }
        }
    }

    /** The rows below the title, whose highlight is still sliding. */
    private fun fadeInRows() {
        list.doOnPreDraw {
            for (child in list.children) {
                if (child.findViewById<View>(R.id.recentName) == null) {
                    continue
                }
                child.alpha = 0f
                child.animate()
                    .alpha(1f)
                    .setDuration(FADE_DURATION_MS)
                    // The dividers are drawn by the list and follow the rows' alpha.
                    .setUpdateListener { list.invalidate() }
                    .start()
            }
        }
    }

    // The shell lets only the shown tab resume, so this runs again whenever the tab is shown.
    override fun onResume() {
        super.onResume()

        adapter.refreshTimes()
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

    private companion object {
        const val FADE_DURATION_MS = 180L
    }
}

internal class RecentsAdapter(
    private val onMode: (RecentsMode) -> Unit,
    private val onSource: (String?) -> Unit,
    private val onLongClick: (View, RecentEntry) -> Unit,
    private val onClick: (RecentEntry) -> Unit
) :
    ListAdapter<RecentsAdapter.Row, RecyclerView.ViewHolder>(RowDiff) {

    sealed class Row {
        data class Title(val mode: RecentsMode, val sources: RecentSources) : Row()
        data class Item(val entry: RecentEntry) : Row()
    }

    fun submit(state: RecentsState, onCommitted: () -> Unit) {
        val items = state.entries.map { Row.Item(it) }
        submitList(listOf(Row.Title(state.mode, state.sources)) + items) { onCommitted() }
    }

    /** "5 minutes ago" grows old while the rows themselves stay the same. */
    fun refreshTimes() {
        if (itemCount > 1) {
            notifyItemRangeChanged(1, itemCount - 1, PAYLOAD_TIME)
        }
    }

    override fun getItemViewType(position: Int): Int =
        if (getItem(position) is Row.Title) TYPE_TITLE else TYPE_ITEM

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_TITLE) {
            TitleHolder(
                inflater.inflate(R.layout.recents_title_item, parent, false), onMode, onSource
            )
        } else {
            ItemHolder(inflater.inflate(R.layout.recents_item, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = getItem(position)) {
            is Row.Title -> (holder as TitleHolder).bind(row)
            is Row.Item -> (holder as ItemHolder).bind(row.entry, onClick, onLongClick)
        }
    }

    override fun onBindViewHolder(
        holder: RecyclerView.ViewHolder,
        position: Int,
        payloads: MutableList<Any>
    ) {
        if (holder is ItemHolder && payloads.isNotEmpty() && payloads.all { it == PAYLOAD_TIME }) {
            // A full bind would also reload the thumbnail.
            holder.bindSubtitle((getItem(position) as Row.Item).entry)
        } else {
            onBindViewHolder(holder, position)
        }
    }

    private class TitleHolder(
        view: View,
        onMode: (RecentsMode) -> Unit,
        onSource: (String?) -> Unit
    ) : RecyclerView.ViewHolder(view) {
        private val modes = view.findViewById<SlidingSelectionLayout>(R.id.recentsModes)
        private val sourceScroller = view.findViewById<View>(R.id.recentsSources)
        private val sourceList =
            view.findViewById<SlidingSelectionLayout>(R.id.recentsSourceList)

        private var shownChoices = emptyList<RecentSource>()

        init {
            val context = view.context
            modes.setColors(
                ContextCompat.getColor(context, R.color.lf_segment_thumb),
                ContextCompat.getColor(context, R.color.lf_segment_track)
            )
            modes.maxWidth =
                context.resources.getDimensionPixelSize(R.dimen.lf_recents_segments_max_width)
            modes.listenToChoices()
            // In the order of the segments.
            modes.onSelect = { onMode(RecentsMode.values()[it]) }
            sourceList.setColors(ContextCompat.getColor(context, R.color.ios_fill))
            // The first chip is every app.
            sourceList.onSelect = { onSource(shownChoices.getOrNull(it - 1)?.key) }
        }

        fun bind(row: Row.Title) {
            modes.select(row.mode.ordinal)
            val choices = row.sources.choices
            sourceScroller.isVisible = choices.isNotEmpty()
            // Hidden chips are kept, so that they are still in place when they come back.
            if (choices.isEmpty()) {
                return
            }
            if (choices != shownChoices) {
                showChips(choices)
            }
            sourceList.select(choices.indexOfFirst { it.key == row.sources.selected } + 1)
        }

        private fun showChips(choices: List<RecentSource>) {
            shownChoices = choices
            sourceList.reset()
            sourceList.removeAllViews()
            val inflater = LayoutInflater.from(sourceList.context)
            for (source in listOf<RecentSource?>(null) + choices) {
                val chip = inflater.inflate(
                    R.layout.recents_source_chip, sourceList, false
                ) as TextView
                chip.text = source?.label
                    ?: sourceList.context.getString(R.string.recents_source_all)
                sourceList.addView(chip)
            }
            sourceList.listenToChoices()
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
            onLongClick: (View, RecentEntry) -> Unit
        ) {
            val context = itemView.context
            @Suppress("DEPRECATION")
            val storageRoot = Environment.getExternalStorageDirectory().path
            name.text = if (entry.path == storageRoot) {
                context.getString(R.string.shell_internal_storage)
            } else {
                RecentPaths.name(entry.path)
            }
            bindSubtitle(entry)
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
            itemView.setOnLongClickListener {
                onLongClick(itemView, entry)
                true
            }
        }

        fun bindSubtitle(entry: RecentEntry) {
            val context = itemView.context
            @Suppress("DEPRECATION")
            val storageRoot = Environment.getExternalStorageDirectory().path
            val parent = if (entry.path == storageRoot) {
                ""
            } else {
                RecentPaths.parentLabel(
                    entry.path, storageRoot, context.getString(R.string.shell_internal_storage)
                )
            }
            val time = DateUtils.getRelativeTimeSpanString(
                entry.lastActivityMillis, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS
            ).toString()
            subtitle.text = if (parent.isEmpty()) {
                time
            } else {
                context.getString(R.string.shell_recent_subtitle, parent, time)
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
        const val PAYLOAD_TIME = "time"
    }
}
