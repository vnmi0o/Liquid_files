/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.preview

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.core.widget.TextViewCompat
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.zhanghai.android.files.R
import me.zhanghai.android.files.compat.getColorCompat
import me.zhanghai.android.files.databinding.LfPreviewPaneBinding
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.filelist.FileItemMenu
import me.zhanghai.android.files.filelist.FileListAdapter
import me.zhanghai.android.files.filelist.name
import me.zhanghai.android.files.provider.archive.isArchivePath
import me.zhanghai.android.files.settings.BooleanSettingLiveData
import me.zhanghai.android.files.settings.SettingLiveData
import me.zhanghai.android.files.ui.GlassMenu
import me.zhanghai.android.files.util.getColorStateListByAttr
import me.zhanghai.android.files.util.getResourceIdByAttr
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
    private val onShownChanged: () -> Unit
) {
    private val context = root.context
    private val density = context.resources.displayMetrics.density

    private var binding: LfPreviewPaneBinding? = null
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
            if (field == value) {
                return
            }
            field = value
            bind()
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
        pane.panePreview.showsFacts = false
        pane.panePreview.onPlay = { listener.openFile(it) }
        pane.panePreview.onTap = { file?.let { listener.previewFile(it) } }
        pane.paneExpandButton.setOnClickListener { file?.let { listener.previewFile(it) } }
        pane.paneOpenButton.setOnClickListener { file?.let { listener.openFile(it) } }
        pane.paneShareButton.setOnClickListener { file?.let { listener.shareFile(it) } }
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
        FileItemMenu.prepare(menu, file, false)
        for (id in BUTTON_ITEM_IDS) {
            menu.findItem(id).isVisible = false
        }
        GlassMenu.show(anchor, menu) { FileItemMenu.perform(it.itemId, file, listener) }
    }

    private fun bind() {
        val pane = binding ?: return
        detailsJob?.cancel()
        detailsJob = null
        val file = file
        pane.paneEmptyText.isVisible = file == null
        pane.paneContentLayout.isVisible = file != null
        if (file == null) {
            pane.panePreview.clear()
            return
        }
        pane.panePreview.bind(file, scope)
        pane.paneNameText.text = file.name
        pane.paneInfoScroll.scrollTo(0, 0)
        val isReadOnly = file.path.fileSystem.isReadOnly
        pane.paneMoveButton.isVisible = !isReadOnly
        pane.paneDeleteButton.isVisible = !isReadOnly
        pane.paneCopyButton.contentDescription = context.getString(
            if (file.path.isArchivePath) R.string.file_item_action_extract else R.string.copy
        )
        val basic = PreviewDetails.basic(file, context)
        showDetails(pane, basic)
        detailsJob = scope.launch {
            val more = withContext(Dispatchers.IO) {
                PreviewDetails.fromContents(file, context) +
                    PreviewDetails.fromMediaStore(file, context)
            }
            if (more.isNotEmpty()) {
                showDetails(pane, basic + more)
            }
        }
    }

    private fun showDetails(pane: LfPreviewPaneBinding, details: List<Pair<Int, String>>) {
        val layout = pane.paneInfoLayout
        layout.removeAllViews()
        // Side by side, large text would break in the middle of words.
        val isStacked = context.resources.configuration.fontScale > 1.3f
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        details.forEachIndexed { index, (labelRes, value) ->
            if (index > 0) {
                val line = View(context)
                line.setBackgroundColor(context.getColorCompat(R.color.ios_separator))
                val height = (density / 2).roundToInt().coerceAtLeast(1)
                layout.addView(
                    line, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height)
                )
            }
            val row = LinearLayout(context)
            row.orientation = if (isStacked) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            val padding = (10 * density).roundToInt()
            row.setPadding(0, padding, 0, padding)
            val label = newText(android.R.attr.textColorSecondary)
            label.setText(labelRes)
            val valueText = newText(android.R.attr.textColorPrimary)
            valueText.text = value
            if (isStacked) {
                row.addView(label)
                row.addView(valueText)
            } else {
                row.addView(label, LinearLayout.LayoutParams(0, wrap, 2f))
                valueText.gravity = Gravity.END
                row.addView(
                    valueText,
                    LinearLayout.LayoutParams(0, wrap, 3f).apply { marginStart = padding }
                )
            }
            layout.addView(row)
        }
    }

    private fun newText(colorAttr: Int): TextView {
        val text = TextView(context)
        TextViewCompat.setTextAppearance(
            text,
            context.getResourceIdByAttr(com.google.android.material.R.attr.textAppearanceBody2)
        )
        text.setTextColor(context.getColorStateListByAttr(colorAttr))
        return text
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
