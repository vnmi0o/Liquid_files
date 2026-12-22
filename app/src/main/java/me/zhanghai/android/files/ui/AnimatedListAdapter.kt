/*
 * Copyright (c) 2018 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import android.os.Handler
import android.os.Looper
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView

abstract class AnimatedListAdapter<T, VH : RecyclerView.ViewHolder>(
    callback: DiffUtil.ItemCallback<T>
) : ListAdapter<T, VH>(callback) {
    private var isAnimating = false
    private var hasShownContents = false

    private val stopAnimationHandler = Handler(Looper.getMainLooper())
    private val stopAnimationRunnable = Runnable { stopAnimation() }

    private val clearAnimationListener = object : RecyclerView.OnScrollListener() {
        override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
            clearAnimation()
        }
    }

    private var recyclerView: RecyclerView? = null
    private var itemAnimator: RecyclerView.ItemAnimator? = null

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)

        this.recyclerView = recyclerView
        recyclerView.addOnScrollListener(clearAnimationListener)
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        super.onDetachedFromRecyclerView(recyclerView)

        recyclerView.removeOnScrollListener(clearAnimationListener)
        ListEnterMotion.finish(recyclerView)
        restoreItemAnimator()
        this.recyclerView = null
    }

    override fun refresh() {
        resetAnimation()
        super.refresh()
    }

    override fun replace(list: List<T>, clear: Boolean) {
        if (clear) {
            resetAnimation()
        }
        super.replace(list, clear)
    }

    override fun clear() {
        resetAnimation()
        super.clear()
    }

    protected fun bindViewHolderAnimation(holder: VH) {
        holder.itemView.clearAnimation()
        if (isAnimating) {
            // The whole list moves as one, so rows and the dividers between them stay together.
            stopAnimation()
            recyclerView?.let {
                ListEnterMotion.startPending(it, !hasShownContents)
                hasShownContents = true
                it.post { restoreItemAnimator() }
            }
        }
    }

    private fun stopAnimation() {
        stopAnimationHandler.removeCallbacks(stopAnimationRunnable)
        isAnimating = false
    }

    private fun clearAnimation() {
        stopAnimation()
        recyclerView?.let {
            for (index in 0..<it.childCount) {
                it.getChildAt(index).clearAnimation()
            }
        }
    }

    private fun resetAnimation() {
        clearAnimation()
        isAnimating = isAnimationEnabled
        // Without this the old folder's rows fade out inside the list while it fades back in,
        // and show through the new rows.
        val animator = recyclerView?.itemAnimator
        if (isAnimating && animator != null) {
            itemAnimator = animator
            recyclerView?.itemAnimator = null
        }
    }

    private fun restoreItemAnimator() {
        val animator = itemAnimator ?: return
        recyclerView?.itemAnimator = animator
        itemAnimator = null
    }

    protected open val isAnimationEnabled: Boolean
        get() = true
}
