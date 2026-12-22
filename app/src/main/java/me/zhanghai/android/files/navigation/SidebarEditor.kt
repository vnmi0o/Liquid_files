/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.navigation

import android.annotation.SuppressLint
import android.content.Context
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import me.zhanghai.android.files.R
import me.zhanghai.android.files.databinding.LfSidebarEditBarBinding
import me.zhanghai.android.files.databinding.LfSidebarEditItemBinding
import me.zhanghai.android.files.util.layoutInflater

/** The row at the top of the sidebar that opens edit mode. */
internal class SidebarEditItem : NavigationItem() {
    override val id: Long = R.string.lf_sidebar_edit.toLong()

    override val iconRes: Int? = null

    override fun getTitle(context: Context): String = context.getString(R.string.lf_sidebar_edit)

    override fun onClick(listener: Listener) {}
}

/** The pencil above the sidebar, which becomes a title and a check mark while editing. */
internal fun LfSidebarEditBarBinding.bindSidebarBar(isEditing: Boolean, onClick: () -> Unit) {
    val context = root.context
    barTitle.text = if (isEditing) context.getString(R.string.lf_sidebar_edit) else null
    barButton.setImageResource(
        if (isEditing) R.drawable.check_icon_control_normal_24dp else R.drawable.edit_icon
    )
    barButton.contentDescription = context.getString(
        if (isEditing) R.string.lf_sidebar_done else R.string.lf_sidebar_edit
    )
    barButton.setOnClickListener { onClick() }
}

/**
 * Rearranges the sidebar in [list]: the sections, the favorites and the pinned folders each move
 * among themselves, by their handle or after a long press. Every move is saved at once.
 *
 * @param onDone adds a bar with a Done button above the rows.
 */
internal class SidebarEditor(private val list: RecyclerView, onDone: (() -> Unit)?) {
    private val hasBar = onDone != null
    private val adapter = SidebarEditAdapter(onDone, ::startDrag, ::moveByStep)
    private val touchHelper = ItemTouchHelper(DragCallback())

    private var items: List<NavigationItem?> = emptyList()
    private var isDragging = false

    fun attach() {
        list.adapter = adapter
        touchHelper.attachToRecyclerView(list)
    }

    fun detach() {
        touchHelper.attachToRecyclerView(null)
    }

    /** Takes the current sidebar rows; a change that arrives during a drag waits for the drop. */
    fun submit(items: List<NavigationItem?>) {
        this.items = items
        if (!isDragging) {
            rebuild()
        }
    }

    private fun rebuild() {
        val entries = mutableMapOf<SidebarSection, MutableList<SidebarEditRow.Entry>>()
        var section: SidebarSection? = null
        for (item in items) {
            if (item == null) {
                break
            }
            if (item.isHeader) {
                section = SidebarSection.entries.find { it.name == item.sectionKey }
                continue
            }
            val key = item.orderKey ?: continue
            val current = section ?: continue
            entries.getOrPut(current) { mutableListOf() } +=
                SidebarEditRow.Entry(key, current, item)
        }
        val order = SidebarOrderSettings.sections
        val rows = mutableListOf<SidebarEditRow>()
        if (hasBar) {
            rows += SidebarEditRow.Bar
        }
        rows += SidebarEditRow.Label(R.string.lf_sidebar_sections)
        rows += order.map { SidebarEditRow.Section(it) }
        for (current in order) {
            val sectionEntries = entries[current] ?: continue
            rows += SidebarEditRow.Label(current.titleRes)
            rows += sectionEntries
        }
        rows += SidebarEditRow.Reset
        adapter.submit(rows)
    }

    private fun startDrag(holder: RecyclerView.ViewHolder) {
        touchHelper.startDrag(holder)
    }

    private fun moveByStep(position: Int, step: Int): Boolean {
        if (!canMove(position, position + step)) {
            return false
        }
        adapter.move(position, position + step)
        save(position + step)
        return true
    }

    private fun canMove(from: Int, to: Int): Boolean {
        val group = adapter.rows.getOrNull(from)?.group ?: return false
        return group == adapter.rows.getOrNull(to)?.group
    }

    /** Saves the order of the group that the row at [position] belongs to. */
    private fun save(position: Int) {
        val rows = adapter.rows
        when (val row = rows[position]) {
            is SidebarEditRow.Section -> SidebarOrderSettings.saveSections(
                rows.filterIsInstance<SidebarEditRow.Section>().map { it.section }
            )
            is SidebarEditRow.Entry -> {
                val keys = rows.filterIsInstance<SidebarEditRow.Entry>()
                    .filter { it.section == row.section }
                    .map { it.key }
                when (row.section) {
                    SidebarSection.FAVORITES -> SidebarOrderSettings.saveFavorites(keys)
                    SidebarSection.PINNED -> SidebarOrderSettings.savePinned(keys)
                    SidebarSection.LOCATIONS -> {}
                }
            }
            else -> {}
        }
    }

    private inner class DragCallback : ItemTouchHelper.Callback() {
        override fun getMovementFlags(
            recyclerView: RecyclerView,
            viewHolder: RecyclerView.ViewHolder
        ): Int {
            val row = adapter.rows.getOrNull(viewHolder.bindingAdapterPosition)
            return if (row?.group != null) {
                makeMovementFlags(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0)
            } else {
                0
            }
        }

        override fun canDropOver(
            recyclerView: RecyclerView,
            current: RecyclerView.ViewHolder,
            target: RecyclerView.ViewHolder
        ): Boolean = canMove(current.bindingAdapterPosition, target.bindingAdapterPosition)

        override fun onMove(
            recyclerView: RecyclerView,
            viewHolder: RecyclerView.ViewHolder,
            target: RecyclerView.ViewHolder
        ): Boolean {
            val from = viewHolder.bindingAdapterPosition
            val to = target.bindingAdapterPosition
            if (!canMove(from, to)) {
                return false
            }
            adapter.move(from, to)
            save(to)
            return true
        }

        override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}

        override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
            super.onSelectedChanged(viewHolder, actionState)

            if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && viewHolder != null) {
                isDragging = true
                viewHolder.itemView.isActivated = true
                viewHolder.itemView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            }
        }

        override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
            super.clearView(recyclerView, viewHolder)

            viewHolder.itemView.isActivated = false
            // This may run during a layout, when the adapter must not change.
            recyclerView.post {
                isDragging = false
                rebuild()
            }
        }
    }
}

private val SidebarSection.titleRes: Int
    @StringRes
    get() =
        when (this) {
            SidebarSection.FAVORITES -> R.string.navigation_section_favorites
            SidebarSection.PINNED -> R.string.navigation_section_pinned
            SidebarSection.LOCATIONS -> R.string.navigation_section_locations
        }

private sealed class SidebarEditRow {
    abstract val key: String

    /** Rows of the same group can trade places; null cannot be dragged. */
    open val group: Any?
        get() = null

    object Bar : SidebarEditRow() {
        override val key: String = "bar"
    }

    object Reset : SidebarEditRow() {
        override val key: String = "reset"
    }

    data class Label(@StringRes val titleRes: Int) : SidebarEditRow() {
        override val key: String
            get() = "label:$titleRes"
    }

    data class Section(val section: SidebarSection) : SidebarEditRow() {
        override val key: String
            get() = "section:${section.name}"

        override val group: Any
            get() = Section::class
    }

    class Entry(
        override val key: String,
        val section: SidebarSection,
        val item: NavigationItem
    ) : SidebarEditRow() {
        override val group: Any
            get() = section
    }
}

private class SidebarEditAdapter(
    private val onDone: (() -> Unit)?,
    private val startDrag: (RecyclerView.ViewHolder) -> Unit,
    private val moveByStep: (Int, Int) -> Boolean
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    val rows = mutableListOf<SidebarEditRow>()

    fun submit(newRows: List<SidebarEditRow>) {
        val oldRows = rows.toList()
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize(): Int = oldRows.size

            override fun getNewListSize(): Int = newRows.size

            override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
                oldRows[oldItemPosition].key == newRows[newItemPosition].key

            // An entry may have a new name or folder colour.
            override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
                newRows[newItemPosition] !is SidebarEditRow.Entry

            // A payload rebinds in place instead of cross-fading.
            override fun getChangePayload(oldItemPosition: Int, newItemPosition: Int): Any = Unit
        })
        rows.clear()
        rows.addAll(newRows)
        diff.dispatchUpdatesTo(this)
    }

    fun move(from: Int, to: Int) {
        rows.add(to, rows.removeAt(from))
        notifyItemMoved(from, to)
    }

    override fun getItemCount(): Int = rows.size

    override fun getItemViewType(position: Int): Int =
        when (rows[position]) {
            SidebarEditRow.Bar -> TYPE_BAR
            is SidebarEditRow.Label -> TYPE_LABEL
            SidebarEditRow.Reset -> TYPE_RESET
            else -> TYPE_ROW
        }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = parent.context.layoutInflater
        return when (viewType) {
            TYPE_BAR -> BarHolder(LfSidebarEditBarBinding.inflate(inflater, parent, false))
            TYPE_LABEL -> LabelHolder(
                inflater.inflate(R.layout.lf_sidebar_edit_label, parent, false) as TextView
            ).also { ViewCompat.setAccessibilityHeading(it.text, true) }
            TYPE_RESET -> ResetHolder(
                inflater.inflate(R.layout.lf_sidebar_edit_reset, parent, false)
            )
            else -> RowHolder(LfSidebarEditItemBinding.inflate(inflater, parent, false))
                .also { holder ->
                    holder.binding.dragHandle.setOnTouchListener { _, event ->
                        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                            startDrag(holder)
                        }
                        false
                    }
                    // For TalkBack, which cannot drag.
                    val context = parent.context
                    ViewCompat.addAccessibilityAction(
                        holder.itemView, context.getString(R.string.lf_sidebar_move_up)
                    ) { _, _ -> moveByStep(holder.bindingAdapterPosition, -1) }
                    ViewCompat.addAccessibilityAction(
                        holder.itemView, context.getString(R.string.lf_sidebar_move_down)
                    ) { _, _ -> moveByStep(holder.bindingAdapterPosition, 1) }
                }
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = rows[position]) {
            SidebarEditRow.Bar ->
                (holder as BarHolder).binding.bindSidebarBar(true) { onDone?.invoke() }
            is SidebarEditRow.Label -> (holder as LabelHolder).text.setText(row.titleRes)
            SidebarEditRow.Reset -> holder.itemView.setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                SidebarOrderSettings.reset()
            }
            is SidebarEditRow.Section -> {
                val binding = (holder as RowHolder).binding
                bindRow(binding, binding.root.context.getString(row.section.titleRes))
                binding.iconImage.isVisible = false
            }
            is SidebarEditRow.Entry -> {
                val binding = (holder as RowHolder).binding
                val context = binding.root.context
                bindRow(binding, row.item.getTitle(context))
                binding.iconImage.isVisible = true
                binding.iconImage.setImageDrawable(row.item.getTileIcon(context))
            }
        }
    }

    private fun bindRow(binding: LfSidebarEditItemBinding, title: String) {
        binding.titleText.text = title
        binding.dragHandle.contentDescription =
            binding.root.context.getString(R.string.lf_sidebar_reorder, title)
    }

    private class BarHolder(val binding: LfSidebarEditBarBinding) :
        RecyclerView.ViewHolder(binding.root)

    private class LabelHolder(val text: TextView) : RecyclerView.ViewHolder(text)

    private class ResetHolder(view: View) : RecyclerView.ViewHolder(view)

    private class RowHolder(val binding: LfSidebarEditItemBinding) :
        RecyclerView.ViewHolder(binding.root)

    private companion object {
        const val TYPE_BAR = 0
        const val TYPE_LABEL = 1
        const val TYPE_ROW = 2
        const val TYPE_RESET = 3
    }
}
