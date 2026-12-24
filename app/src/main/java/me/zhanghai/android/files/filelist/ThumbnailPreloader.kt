/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.Coil
import coil.request.Disposable
import coil.request.ImageRequest
import kotlin.math.abs
import kotlin.math.min

/**
 * Loads the thumbnails just beyond the edge that the list scrolls towards. Rows cannot do so
 * themselves, as an image view only loads once it is attached.
 */
class ThumbnailPreloader(
    private val createRequest: (position: Int) -> ImageRequest?
) : RecyclerView.OnScrollListener() {
    private val requests = LinkedHashMap<Int, Disposable?>()
    private var isForward = true

    override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
        if (dy == 0) {
            return
        }
        // What a fast fling passes would be off the screen again before it is ready. What is still
        // waiting from before, or from the other direction, would be made ahead of the tiles on
        // the screen.
        val isFast = abs(dy) > recyclerView.height / MAX_SPEED_DIVISOR
        if (isFast || (dy > 0) != isForward) {
            clear()
        }
        isForward = dy > 0
        if (isFast) {
            return
        }
        val layoutManager = recyclerView.layoutManager as? LinearLayoutManager ?: return
        val first = layoutManager.findFirstVisibleItemPosition()
        val last = layoutManager.findLastVisibleItemPosition()
        if (first == RecyclerView.NO_POSITION || last == RecyclerView.NO_POSITION) {
            return
        }
        val count = ((last - first + 1) / 2).coerceIn(1, MAX_COUNT)
        val itemCount = recyclerView.adapter?.itemCount ?: return
        for (offset in 1..count) {
            val position = if (dy > 0) last + offset else first - offset
            if (position !in 0..<itemCount || position in requests) {
                continue
            }
            requests[position] = createRequest(position)
                ?.let { Coil.imageLoader(recyclerView.context).enqueue(it) }
        }
        val iterator = requests.values.iterator()
        while (requests.size > MAX_COUNT * 2 && iterator.hasNext()) {
            iterator.next()?.dispose()
            iterator.remove()
        }
    }

    private var prefetchStart: Runnable? = null
    private val prefetching = HashSet<Disposable>()
    private var prefetchGeneration = 0
    private var prefetchPosition = 0

    /**
     * Prepares the pictures of the whole folder, a few at a time, so that a fling finds them
     * ready instead of showing empty tiles.
     */
    fun prefetch(recyclerView: RecyclerView) {
        stopPrefetch(recyclerView)
        val generation = prefetchGeneration
        val start = Runnable {
            repeat(PREFETCH_PARALLEL) { prefetchNext(recyclerView, generation) }
        }
        prefetchStart = start
        // After the tiles on the screen have asked for theirs.
        recyclerView.postDelayed(start, PREFETCH_DELAY_MILLIS)
    }

    fun stopPrefetch(recyclerView: RecyclerView) {
        ++prefetchGeneration
        prefetchStart?.let { recyclerView.removeCallbacks(it) }
        prefetchStart = null
        prefetching.forEach { it.dispose() }
        prefetching.clear()
        prefetchPosition = 0
    }

    private fun prefetchNext(recyclerView: RecyclerView, generation: Int) {
        if (generation != prefetchGeneration) {
            return
        }
        prefetching.removeAll { it.isDisposed || it.job.isCompleted }
        val count = min(recyclerView.adapter?.itemCount ?: 0, MAX_PREFETCH)
        while (prefetchPosition < count) {
            val request = createRequest(prefetchPosition++) ?: continue
            val next = { recyclerView.post { prefetchNext(recyclerView, generation) } }
            prefetching += Coil.imageLoader(recyclerView.context).enqueue(
                request.newBuilder()
                    .listener(onError = { _, _ -> next() }, onSuccess = { _, _ -> next() })
                    .build()
            )
            return
        }
    }

    /** Call when positions mean other files or sizes than before. */
    fun clear() {
        requests.values.forEach { it?.dispose() }
        requests.clear()
    }

    private companion object {
        const val MAX_COUNT = 32
        const val MAX_SPEED_DIVISOR = 30
        const val MAX_PREFETCH = 400
        const val PREFETCH_PARALLEL = 2
        const val PREFETCH_DELAY_MILLIS = 600L
    }
}
