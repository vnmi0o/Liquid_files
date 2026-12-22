/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.preview

import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import java8.nio.file.Path
import kotlinx.coroutines.CoroutineScope
import me.zhanghai.android.files.file.FileItem

/** One page per file, for the preview card and for the pane. */
internal class PreviewPagesAdapter(
    private val scope: CoroutineScope,
    private val showsFacts: Boolean,
    private val onPlay: ((FileItem) -> Unit)?,
    private val onTap: () -> Unit
) : RecyclerView.Adapter<PreviewPagesAdapter.ViewHolder>() {
    class ViewHolder(val content: PreviewContentView) : RecyclerView.ViewHolder(content) {
        var page = RecyclerView.NO_POSITION
    }

    var files: List<FileItem> = emptyList()
        private set

    private var currentPage = 0

    private val holders = mutableSetOf<ViewHolder>()

    // Stable, so that a page stays as it is, zoomed in or scrolled, when the folder is read again.
    private val ids = mutableMapOf<Path, Long>()

    var scrollPaddingBottom = 0
        set(value) {
            field = value
            for (holder in holders) {
                holder.content.scrollPaddingBottom = value
            }
        }

    init {
        setHasStableIds(true)
    }

    fun submit(newFiles: List<FileItem>) {
        val isSame = files.size == newFiles.size &&
            files.indices.all { PreviewPolicy.isSameContents(files[it], newFiles[it]) }
        files = newFiles
        if (!isSame) {
            notifyDataSetChanged()
        }
    }

    /** The pages beside [page] only load what is on this device, and forget their zoom. */
    fun setCurrentPage(page: Int) {
        currentPage = page
        for (holder in holders) {
            holder.content.isCurrent = holder.page == page
        }
    }

    fun canDragAway(): Boolean =
        holders.find { it.page == currentPage }?.content?.canDragAway == true

    override fun getItemCount(): Int = files.size

    override fun getItemId(position: Int): Long =
        ids.getOrPut(files[position].path) { ids.size.toLong() }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val content = PreviewContentView(parent.context)
        content.layoutParams = RecyclerView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        )
        content.showsFacts = showsFacts
        content.onPlay = onPlay
        content.onTap = onTap
        return ViewHolder(content)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holders += holder
        holder.page = position
        val content = holder.content
        content.scrollPaddingBottom = scrollPaddingBottom
        content.isCurrent = position == currentPage
        content.bind(files[position], scope)
    }

    override fun onViewRecycled(holder: ViewHolder) {
        holders -= holder
        holder.page = RecyclerView.NO_POSITION
        holder.content.clear()
    }
}

/**
 * Has the pages beside the current one ready before a swipe shows them. Those further away give
 * back their bitmaps and open files at once.
 */
internal fun ViewPager2.keepNeighbors() {
    offscreenPageLimit = 1
    val pages = getChildAt(0) as RecyclerView
    pages.setItemViewCacheSize(0)
    // A folder that is read again or sorted should not send its pages flying.
    pages.itemAnimator = null
}
