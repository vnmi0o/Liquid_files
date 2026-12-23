/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.preview

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.lifecycle.ViewModel
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.zhanghai.android.files.R
import me.zhanghai.android.files.databinding.LfPreviewPaneBinding
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.file.isApk
import me.zhanghai.android.files.filelist.FileItemMenu
import me.zhanghai.android.files.filelist.FileListAdapter
import me.zhanghai.android.files.filelist.OpenApkDialogFragment
import me.zhanghai.android.files.filelist.name
import me.zhanghai.android.files.provider.archive.isArchivePath
import me.zhanghai.android.files.settings.BooleanSettingLiveData
import me.zhanghai.android.files.settings.SettingLiveData
import me.zhanghai.android.files.ui.GlassMenu
import me.zhanghai.android.files.util.layoutInflater
import me.zhanghai.android.files.util.valueCompat
import kotlin.math.roundToInt

/** Keeps the previewed file across a rotation. */
class PreviewPaneViewModel : ViewModel() {
    var file: FileItem? = null
}

/**
 * The preview beside the list on wide windows. It takes its room from [content], the list's
 * container inside [root], and only while the window is wide enough for both.
 */
class PreviewPane(
    private val root: FrameLayout,
    private val content: View,
    private val scope: CoroutineScope,
    private val listener: FileListAdapter.Listener,
    private val apkListener: OpenApkDialogFragment.Listener,
    /** The files to swipe through, in the order they are listed. */
    private val getFiles: () -> List<FileItem>,
    private val onSwiped: (FileItem) -> Unit,
    private val onShownChanged: () -> Unit
) {
    private val context = root.context
    private val density = context.resources.displayMetrics.density

    private var binding: LfPreviewPaneBinding? = null
    private var pagesAdapter: PreviewPagesAdapter? = null
    private var actionBar: PreviewActionBar? = null
    private var isSettingPage = false
    private var isSwiping = false
    private var paneWidth = 0
    private var detailsJob: Job? = null

    /** False while picking files, where a tap has to pick. */
    var isAllowed = false
        set(value) {
            field = value
            update()
        }

    /** Whether there is room for the pane, shown or not. */
    var isAvailable = false
        private set

    var isShown = false
        private set

    var file: FileItem? = null
        set(value) {
            val isSame = field == value
            field = value
            updatePages()
            if (!isSame) {
                bind()
            }
        }

    init {
        root.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight,
            oldBottom ->
            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) {
                root.post {
                    if (root.isAttachedToWindow) {
                        update()
                    }
                }
            }
        }
    }

    private fun update() {
        val widthDp = PreviewLayoutMath.paneWidthDp(
            (root.width / density).toInt(), (root.height / density).toInt()
        )
        val wasAvailable = isAvailable
        isAvailable = isAllowed && widthDp > 0
        val shouldShow = isAvailable && setting.valueCompat
        val newWidth = if (shouldShow) (widthDp * density).roundToInt() else 0
        if (newWidth != paneWidth) {
            paneWidth = newWidth
            content.updateLayoutParams<ViewGroup.MarginLayoutParams> { marginEnd = newWidth }
            if (shouldShow) {
                val pane = binding ?: createPane().also { binding = it }
                pane.root.layoutParams = newLayoutParams()
            }
            binding?.root?.isVisible = shouldShow
        }
        if (shouldShow != isShown || isAvailable != wasAvailable) {
            isShown = shouldShow
            onShownChanged()
        }
    }

    private fun newLayoutParams() =
        FrameLayout.LayoutParams(paneWidth, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END)

    private fun createPane(): LfPreviewPaneBinding {
        val pane = LfPreviewPaneBinding.inflate(context.layoutInflater, root, false)
        pane.paneTile.clipToOutline = true
        val adapter = PreviewPagesAdapter(scope, false, { listener.openFile(it) }) {
            file?.let { listener.previewFile(it) }
        }
        pagesAdapter = adapter
        pane.panePager.adapter = adapter
        pane.panePager.keepNeighbors()
        pane.panePager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                adapter.setCurrentPage(position)
                val newFile = adapter.files.getOrNull(position)
                if (!isSettingPage && newFile != null && file != null &&
                    newFile.path != file?.path) {
                    isSwiping = true
                    onSwiped(newFile)
                    isSwiping = false
                }
            }
        })
        val bar = PreviewActionBar(
            context, pane.panePager, PreviewActionBar.Actions(
                open = { listener.openFile(it) },
                install = { apkListener.installApk(it) },
                viewContents = { apkListener.viewApk(it) },
                share = { listener.shareFile(it) }
            )
        )
        bar.onWindowFocused = {
            file?.let { if (it.mimeType.isApk) bindDetails(pane, it) }
        }
        actionBar = bar
        pane.paneTile.addView(bar, bar.newLayoutParams())
        adapter.scrollPaddingBottom = bar.coveredHeight
        pane.paneExpandButton.setOnClickListener { file?.let { listener.previewFile(it) } }
        pane.paneMoveButton.setOnClickListener { file?.let { listener.cutFile(it) } }
        pane.paneCopyButton.setOnClickListener { file?.let { listener.copyFile(it) } }
        pane.paneDeleteButton.setOnClickListener { file?.let { listener.confirmDeleteFile(it) } }
        pane.paneMoreButton.setOnClickListener { button -> file?.let { showMore(button, it) } }
        ViewCompat.setOnApplyWindowInsetsListener(pane.root) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val isRtl = view.layoutDirection == View.LAYOUT_DIRECTION_RTL
            view.updatePadding(
                left = if (isRtl) bars.left else 0, top = bars.top,
                right = if (isRtl) 0 else bars.right
            )
            // The selection bar may float over the end of it.
            pane.paneInfoScroll.updatePadding(
                bottom = bars.bottom + (SELECTION_BAR_ROOM_DP * density).roundToInt()
            )
            insets
        }
        root.addView(pane.root, 0, newLayoutParams())
        ViewCompat.requestApplyInsets(pane.root)
        return pane
    }

    private fun showMore(anchor: View, file: FileItem) {
        val menu = PopupMenu(context, anchor).apply { inflate(R.menu.file_item) }.menu
        FileItemMenu.prepare(menu, file, false, listener.canSyncFolders)
        for (id in BUTTON_ITEM_IDS) {
            menu.findItem(id).isVisible = false
        }
        GlassMenu.show(anchor, menu) { FileItemMenu.perform(it.itemId, file, listener) }
    }

    private fun updatePages() {
        val pager = binding?.panePager ?: return
        val adapter = pagesAdapter ?: return
        val file = file
        if (file == null) {
            adapter.submit(emptyList())
            return
        }
        // After a swipe the pager is already there, and still moving.
        if (isSwiping) {
            return
        }
        val files = getFiles()
        var position = files.indexOfFirst { it.path == file.path }
        isSettingPage = true
        if (position != -1) {
            adapter.submit(files)
        } else {
            adapter.submit(listOf(file))
            position = 0
        }
        if (pager.currentItem != position) {
            pager.setCurrentItem(position, false)
        }
        // A pager that was empty in between believes it is still there.
        (pager.getChildAt(0) as RecyclerView).scrollToPosition(position)
        adapter.setCurrentPage(position)
        isSettingPage = false
    }

    private fun bind() {
        val pane = binding ?: return
        detailsJob?.cancel()
        detailsJob = null
        val file = file
        pane.paneEmptyText.isVisible = file == null
        pane.paneContentLayout.isVisible = file != null
        if (file == null) {
            return
        }
        actionBar?.bind(file)
        pane.paneNameText.text = file.name
        pane.paneInfoScroll.scrollTo(0, 0)
        val isReadOnly = file.path.fileSystem.isReadOnly
        pane.paneMoveButton.isVisible = !isReadOnly
        pane.paneDeleteButton.isVisible = !isReadOnly
        pane.paneCopyButton.contentDescription = context.getString(
            if (file.path.isArchivePath) R.string.file_item_action_extract else R.string.copy
        )
        PreviewFacts.show(pane.paneInfoLayout, PreviewDetails.basic(file, context))
        bindDetails(pane, file)
    }

    private fun bindDetails(pane: LfPreviewPaneBinding, file: FileItem) {
        val basic = PreviewDetails.basic(file, context)
        detailsJob?.cancel()
        detailsJob = scope.launch {
            val more = withContext(Dispatchers.IO) {
                PreviewDetails.fromContents(file, context) +
                    PreviewDetails.fromMediaStore(file, context)
            }
            if (more.isNotEmpty()) {
                PreviewFacts.show(pane.paneInfoLayout, basic + more)
            }
        }
    }

    companion object {
        /** Off: a tap previews a file in the sheet, on any window. */
        val setting: SettingLiveData<Boolean> = BooleanSettingLiveData(
            R.string.pref_key_preview_pane, R.bool.pref_default_value_preview_pane
        )

        private const val SELECTION_BAR_ROOM_DP = 88

        private val BUTTON_ITEM_IDS = listOf(
            R.id.action_preview, R.id.action_cut, R.id.action_copy, R.id.action_delete,
            R.id.action_share
        )
    }
}
