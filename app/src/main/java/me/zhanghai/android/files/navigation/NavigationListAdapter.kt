/*
 * Copyright (c) 2018 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.navigation

import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.RecyclerView
import me.zhanghai.android.files.R
import me.zhanghai.android.files.databinding.LfSidebarEditBarBinding
import me.zhanghai.android.files.databinding.NavigationDividerItemBinding
import me.zhanghai.android.files.databinding.NavigationHeaderItemBinding
import me.zhanghai.android.files.databinding.NavigationItemBinding
import me.zhanghai.android.files.ui.SimpleAdapter
import me.zhanghai.android.files.util.layoutInflater

class NavigationListAdapter(
    private val listener: NavigationItem.Listener,
    private val onHeaderClick: (NavigationItem) -> Unit,
    private val onEditClick: () -> Unit
) : SimpleAdapter<NavigationItem?, RecyclerView.ViewHolder>() {
    private var foldedSections = emptySet<String>()

    private var checkedId: Long? = null
    private var isCheckedIdStale = true

    fun show(items: List<NavigationItem?>, foldedSections: Set<String>) {
        this.foldedSections = foldedSections
        isCheckedIdStale = true
        replace(items)
    }

    fun notifyCheckedChanged() {
        isCheckedIdStale = true
        notifyItemRangeChanged(0, itemCount, PAYLOAD_CHECKED_CHANGED)
    }

    /** Only one row is highlighted: the open folder's own entry, or else the open screen. */
    private fun isChecked(item: NavigationItem): Boolean {
        if (isCheckedIdStale) {
            isCheckedIdStale = false
            checkedId = findCheckedItem()?.id
        }
        return item.id == checkedId
    }

    private fun findCheckedItem(): NavigationItem? {
        val items = list.filterNotNull()
        val destination =
            items.filterIsInstance<DestinationItem>().firstOrNull { it.isChecked(listener) }
        if (destination != null && !destination.showsFolders) {
            return destination
        }
        return items.firstOrNull { it !is DestinationItem && it.isChecked(listener) } ?: destination
    }

    override val hasStableIds: Boolean
        get() = true

    override fun getItemId(position: Int): Long =
        getItem(position)?.id ?: list.subList(0, position).count { it == null }.toLong()

    override fun getItemViewType(position: Int): Int {
        val item = getItem(position)
        val viewType = when {
            item == null -> ViewType.DIVIDER
            item is SidebarEditItem -> ViewType.EDIT
            item.isHeader -> ViewType.HEADER
            else -> ViewType.ITEM
        }
        return viewType.ordinal
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = parent.context.layoutInflater
        return when (ViewType.entries[viewType]) {
            ViewType.ITEM -> ItemHolder(NavigationItemBinding.inflate(inflater, parent, false))
            ViewType.HEADER ->
                HeaderHolder(NavigationHeaderItemBinding.inflate(inflater, parent, false)).apply {
                    ViewCompat.setAccessibilityHeading(binding.root, true)
                }
            ViewType.DIVIDER ->
                DividerHolder(NavigationDividerItemBinding.inflate(inflater, parent, false))
            ViewType.EDIT -> EditHolder(LfSidebarEditBarBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        throw UnsupportedOperationException()
    }

    override fun onBindViewHolder(
        holder: RecyclerView.ViewHolder,
        position: Int,
        payloads: List<Any>
    ) {
        val item = getItem(position) ?: return
        if (holder is ItemHolder) {
            bindItem(holder.binding, item, payloads.isNotEmpty())
        } else if (holder is HeaderHolder && payloads.isEmpty()) {
            bindHeader(holder, item)
        } else if (holder is EditHolder && payloads.isEmpty()) {
            holder.binding.bindSidebarBar(false, onEditClick)
        }
    }

    private fun bindItem(
        binding: NavigationItemBinding,
        item: NavigationItem,
        isCheckedOnly: Boolean
    ) {
        val checked = isChecked(item)
        binding.itemLayout.isChecked = checked
        // Announced by TalkBack; the highlight itself follows the checked state.
        binding.itemLayout.isSelected = checked
        if (isCheckedOnly) {
            return
        }
        binding.itemLayout.setOnClickListener { item.onClick(listener) }
        if (item.hasLongClickAction) {
            binding.itemLayout.setOnLongClickListener { item.onLongClick(listener) }
        } else {
            binding.itemLayout.setOnLongClickListener(null)
            binding.itemLayout.isLongClickable = false
        }
        val context = binding.itemLayout.context
        binding.iconImage.setImageDrawable(item.getTileIcon(context))
        binding.titleText.text = item.getTitle(context)
        binding.subtitleText.text = item.getSubtitle(context)
    }

    private fun bindHeader(holder: HeaderHolder, item: NavigationItem) {
        val binding = holder.binding
        val context = binding.root.context
        val folded = item.sectionKey in foldedSections
        binding.headerText.text = item.getTitle(context)
        binding.root.setOnClickListener { onHeaderClick(item) }
        ViewCompat.setStateDescription(
            binding.root,
            context.getString(
                if (folded) R.string.sidebar_section_collapsed else R.string.sidebar_section_expanded
            )
        )
        val isRtl = context.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val rotation = if (folded) 0f else if (isRtl) -90f else 90f
        binding.headerChevron.animate().cancel()
        if (holder.boundId == item.id) {
            binding.headerChevron.animate().rotation(rotation).setDuration(CHEVRON_MILLIS).start()
        } else {
            holder.boundId = item.id
            binding.headerChevron.rotation = rotation
        }
    }

    companion object {
        private val PAYLOAD_CHECKED_CHANGED = Any()
        private const val CHEVRON_MILLIS = 200L
    }

    private enum class ViewType {
        ITEM,
        HEADER,
        DIVIDER,
        EDIT
    }

    private class HeaderHolder(
        val binding: NavigationHeaderItemBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        var boundId: Long? = null
    }

    private class ItemHolder(val binding: NavigationItemBinding) : RecyclerView.ViewHolder(
        binding.root
    )

    private class EditHolder(val binding: LfSidebarEditBarBinding) : RecyclerView.ViewHolder(
        binding.root
    )

    private class DividerHolder(
        val binding: NavigationDividerItemBinding
    ) : RecyclerView.ViewHolder(binding.root)
}
