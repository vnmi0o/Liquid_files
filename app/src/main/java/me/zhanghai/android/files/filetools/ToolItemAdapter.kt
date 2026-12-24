/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filetools

import android.annotation.SuppressLint
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import coil.dispose
import coil.load
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import me.zhanghai.android.files.R
import me.zhanghai.android.files.file.fileSize
import me.zhanghai.android.files.file.iconRes
import me.zhanghai.android.files.filelist.name
import me.zhanghai.android.files.filelist.supportsThumbnail
import me.zhanghai.android.files.home.CategoryColors
import me.zhanghai.android.files.util.layoutInflater

/** Shows the one [view], which keeps what was entered while it is scrolled away. */
class SingleViewAdapter(private val view: View) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    override fun getItemCount(): Int = 1

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        (view.parent as? ViewGroup)?.removeView(view)
        return object : RecyclerView.ViewHolder(view) {}.apply { setIsRecyclable(false) }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {}
}

/** The pictures, pages or PDFs in the order they will have; dragged by a handle or long press. */
class ToolItemAdapter(
    private val viewModel: FileToolViewModel,
    private val scope: CoroutineScope,
    private val onOpen: (ScanPage) -> Unit
) : RecyclerView.Adapter<ToolItemAdapter.Holder>() {
    private var items: List<ToolItem> = emptyList()
    private var isDragging = false

    private val touchHelper = ItemTouchHelper(DragCallback())

    fun attach(list: RecyclerView) {
        touchHelper.attachToRecyclerView(list)
    }

    @SuppressLint("NotifyDataSetChanged")
    fun submit(newItems: List<ToolItem>) {
        if (isDragging) {
            return
        }
        items = newItems
        // The numbers of the pages change too.
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = items.size

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val context = parent.context
        val holder =
            Holder(context.layoutInflater.inflate(R.layout.file_tool_item, parent, false))
        holder.handle.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN && !viewModel.isRunning) {
                touchHelper.startDrag(holder)
            }
            false
        }
        holder.remove.setOnClickListener {
            val item = items.getOrNull(holder.bindingAdapterPosition)
            if (item != null && !viewModel.isRunning) {
                viewModel.remove(item)
            }
        }
        // For TalkBack, which cannot drag.
        ViewCompat.addAccessibilityAction(
            holder.itemView, context.getString(R.string.lf_sidebar_move_up)
        ) { _, _ -> moveByStep(holder.bindingAdapterPosition, -1) }
        ViewCompat.addAccessibilityAction(
            holder.itemView, context.getString(R.string.lf_sidebar_move_down)
        ) { _, _ -> moveByStep(holder.bindingAdapterPosition, 1) }
        return holder
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val context = holder.itemView.context
        holder.job?.cancel()
        holder.image.dispose()
        holder.image.clearColorFilter()
        val title: String
        when (val item = items[position]) {
            is ToolItem.Source -> {
                val file = item.file
                title = file.name
                holder.subtitle.text = file.attributes.fileSize.formatHumanReadable(context)
                val iconRes = file.mimeType.iconRes
                // The icon has the colour it has in the file list.
                CategoryColors.colorForMime(context, file.mimeType.value)
                    ?.let { holder.image.setColorFilter(it) }
                if (file.supportsThumbnail) {
                    holder.image.load(file.path to file.attributes) {
                        size(context.resources.getDimensionPixelSize(R.dimen.file_tool_thumbnail))
                        placeholder(iconRes)
                        error(iconRes)
                        listener(onSuccess = { _, _ -> holder.image.clearColorFilter() })
                    }
                } else {
                    holder.image.setImageResource(iconRes)
                }
                holder.itemView.setOnClickListener(null)
                holder.itemView.isClickable = false
            }
            is ToolItem.Scan -> {
                val page = item.page
                title = context.getString(R.string.file_tool_page, position + 1)
                val look = context.getString(page.look.titleRes)
                holder.subtitle.text = if (ScanMath.isWholePhoto(page.corners)) {
                    context.getString(R.string.file_tool_whole_photo, look)
                } else {
                    look
                }
                val thumbnail = viewModel.getThumbnail(page)
                holder.image.setImageBitmap(thumbnail)
                if (thumbnail == null) {
                    holder.job = scope.launch {
                        holder.image.setImageBitmap(viewModel.loadThumbnail(page))
                    }
                }
                holder.itemView.setOnClickListener {
                    if (!viewModel.isRunning) {
                        onOpen(page)
                    }
                }
            }
        }
        holder.title.text = title
        holder.handle.contentDescription = context.getString(R.string.lf_sidebar_reorder, title)
        holder.remove.contentDescription = context.getString(R.string.file_tool_remove, title)
    }

    override fun onViewRecycled(holder: Holder) {
        holder.job?.cancel()
    }

    private fun move(from: Int, to: Int) {
        items = items.toMutableList().apply { add(to, removeAt(from)) }
        notifyItemMoved(from, to)
    }

    private fun moveByStep(position: Int, step: Int): Boolean {
        if (viewModel.isRunning || position !in items.indices ||
            position + step !in items.indices) {
            return false
        }
        move(position, position + step)
        viewModel.setItems(items)
        return true
    }

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val image: ImageView = view.findViewById<ImageView>(R.id.fileToolItemImage)
            .apply { clipToOutline = true }
        val title: TextView = view.findViewById(R.id.fileToolItemTitle)
        val subtitle: TextView = view.findViewById(R.id.fileToolItemSubtitle)
        val remove: View = view.findViewById(R.id.fileToolItemRemove)
        val handle: View = view.findViewById(R.id.fileToolItemHandle)
        var job: Job? = null
    }

    private inner class DragCallback : ItemTouchHelper.Callback() {
        override fun getMovementFlags(
            recyclerView: RecyclerView,
            viewHolder: RecyclerView.ViewHolder
        ): Int =
            if (viewHolder is Holder && !viewModel.isRunning) {
                makeMovementFlags(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0)
            } else {
                0
            }

        override fun canDropOver(
            recyclerView: RecyclerView,
            current: RecyclerView.ViewHolder,
            target: RecyclerView.ViewHolder
        ): Boolean = target is Holder

        override fun onMove(
            recyclerView: RecyclerView,
            viewHolder: RecyclerView.ViewHolder,
            target: RecyclerView.ViewHolder
        ): Boolean {
            val from = viewHolder.bindingAdapterPosition
            val to = target.bindingAdapterPosition
            if (target !is Holder || from !in items.indices || to !in items.indices) {
                return false
            }
            move(from, to)
            return true
        }

        override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}

        override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
            super.onSelectedChanged(viewHolder, actionState)

            if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && viewHolder != null) {
                isDragging = true
                viewHolder.itemView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            }
        }

        override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
            super.clearView(recyclerView, viewHolder)

            // This may run during a layout, when the adapter must not change.
            recyclerView.post {
                if (isDragging) {
                    isDragging = false
                    viewModel.setItems(items)
                }
            }
        }
    }
}

val ScanLook.titleRes: Int
    get() = when (this) {
        ScanLook.ORIGINAL -> R.string.file_tool_look_original
        ScanLook.ENHANCED -> R.string.file_tool_look_enhanced
        ScanLook.GRAYSCALE -> R.string.file_tool_look_grayscale
        ScanLook.BLACK_AND_WHITE -> R.string.file_tool_look_black_and_white
    }
