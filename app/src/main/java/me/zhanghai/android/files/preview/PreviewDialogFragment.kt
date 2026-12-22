/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.preview

import android.app.Dialog
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentDialog
import androidx.activity.addCallback
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.example.liquidglass.LiquidGlassView
import kotlinx.coroutines.CoroutineScope
import kotlinx.parcelize.Parcelize
import me.zhanghai.android.files.R
import me.zhanghai.android.files.adaptive.GlassStyle
import me.zhanghai.android.files.databinding.LfPreviewSheetBinding
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.filelist.name
import me.zhanghai.android.files.util.ParcelableArgs
import me.zhanghai.android.files.util.args
import me.zhanghai.android.files.util.getDrawableByAttr
import me.zhanghai.android.files.util.isLightTheme
import me.zhanghai.android.files.util.putArgs
import me.zhanghai.android.files.util.show
import me.zhanghai.android.files.util.viewModels
import kotlin.math.min
import kotlin.math.roundToInt

/** A quick look at a file over the list it is in; swiping goes to the files next to it. */
class PreviewDialogFragment : AppCompatDialogFragment() {
    private val args by args<Args>()

    private val viewModel by viewModels { { PreviewViewModel() } }

    private val listener: Listener
        get() = requireParentFragment() as Listener

    private var binding: LfPreviewSheetBinding? = null

    private var adapter: PageAdapter? = null

    private var actionBar: LiquidGlassView? = null

    private val currentFile: FileItem
        get() = viewModel.files[viewModel.position]

    override fun getTheme(): Int = R.style.ThemeOverlay_LiquidFiles_Preview

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (viewModel.files.isEmpty()) {
            val files = listener.previewFiles
            val position = files.indexOfFirst { it.path == args.file.path }
            if (position != -1) {
                viewModel.files = files
                viewModel.position = position
            } else {
                viewModel.files = listOf(args.file)
            }
        }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState)
        (dialog as ComponentDialog).onBackPressedDispatcher.addCallback(this) { close() }
        dialog.setOnKeyListener { _, keyCode, event -> onKey(keyCode, event) }
        return dialog
    }

    override fun onStart() {
        super.onStart()

        val window = requireDialog().window!!
        window.setLayout(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT
        )
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val attributes = window.attributes
            attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            window.attributes = attributes
        }
        // The status bar lies over the dimmed screen, the navigation bar maybe over the card.
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars =
            resources.configuration.screenWidthDp < 600 && requireContext().isLightTheme
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View =
        LfPreviewSheetBinding.inflate(inflater, container, false)
            .also { binding = it }
            .root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val binding = binding!!
        ViewCompat.setAccessibilityPaneTitle(binding.previewCard, getString(R.string.lf_preview))
        binding.previewCloseButton.setOnClickListener { close() }
        val onPlay: ((FileItem) -> Unit)? = if (args.hasActions) listener::openFile else null
        val adapter = PageAdapter(
            viewModel.files, viewLifecycleOwner.lifecycleScope, onPlay, ::toggleActionBar
        )
        this.adapter = adapter
        val pager = binding.previewPager
        pager.adapter = adapter
        // A page out of sight gives back its bitmaps and its open file.
        pager.recyclerView.setItemViewCacheSize(0)
        pager.setCurrentItem(viewModel.position, false)
        pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                viewModel.position = position
                bindHeader(binding, currentFile)
                setActionBarShown(true)
            }
        })
        bindHeader(binding, currentFile)
        if (args.hasActions) {
            addActionBar(binding)
        }
        val sheet = binding.previewSheet
        sheet.canDragContent = {
            val page = pager.recyclerView.findViewHolderForAdapterPosition(pager.currentItem)
                ?.itemView as? PreviewContentView
            pager.scrollState == ViewPager2.SCROLL_STATE_IDLE && page?.canDragAway == true
        }
        sheet.onBottomInsetChanged = { onBottomInsetChanged(pager, adapter, it) }
        sheet.onDismissed = { dismissAllowingStateLoss() }
        if (savedInstanceState == null) {
            sheet.doubleTapDeadline = args.tappedAt + ViewConfiguration.getDoubleTapTimeout()
            sheet.onDoubleTap = { openFile(currentFile) }
            sheet.enter()
        } else {
            sheet.show()
        }
    }

    override fun onDestroyView() {
        binding?.let {
            it.previewSheet.onDismissed = null
            it.previewSheet.onDoubleTap = null
            it.previewPager.adapter = null
        }
        binding = null
        adapter = null
        actionBar = null

        super.onDestroyView()
    }

    private val ViewPager2.recyclerView: RecyclerView
        get() = getChildAt(0) as RecyclerView

    private fun bindHeader(binding: LfPreviewSheetBinding, file: FileItem) {
        binding.previewNameText.text = file.name
        binding.previewDescriptionText.text = PreviewDetails.summary(file, requireContext())
    }

    private fun close() {
        val sheet = binding?.previewSheet
        if (sheet != null) {
            sheet.dismiss()
        } else {
            dismissAllowingStateLoss()
        }
    }

    private fun onKey(keyCode: Int, event: KeyEvent): Boolean {
        val pager = binding?.previewPager ?: return false
        val isRtl = pager.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val step = when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> if (isRtl) 1 else -1
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (isRtl) -1 else 1
            // Closes what it opened, unless it is about to press a button.
            KeyEvent.KEYCODE_SPACE -> {
                if (requireDialog().currentFocus?.isClickable == true) {
                    return false
                }
                if (event.action == KeyEvent.ACTION_UP) {
                    close()
                }
                return true
            }
            else -> return false
        }
        if (event.action == KeyEvent.ACTION_DOWN) {
            val position = pager.currentItem + step
            if (position in viewModel.files.indices) {
                pager.setCurrentItem(position, true)
            }
        }
        return true
    }

    private fun addActionBar(binding: LfPreviewSheetBinding) {
        val context = requireContext()
        val density = resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density).roundToInt()
        val bar = LiquidGlassView(context)
        val color = GlassStyle.glyphColor(bar)
        val open = TextView(context)
        open.setText(R.string.lf_preview_open)
        open.gravity = Gravity.CENTER
        open.maxLines = 1
        open.typeface = Typeface.DEFAULT_BOLD
        // The capsule has a fixed height, so the label stops growing where it would be cut off.
        val textSize =
            TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 16f, resources.displayMetrics)
        open.setTextSize(TypedValue.COMPLEX_UNIT_PX, min(textSize, 22 * density))
        open.setTextColor(color)
        open.setPadding(dp(24), 0, dp(24), 0)
        open.setOnClickListener { openFile(currentFile) }
        val share = ImageView(context)
        share.setImageResource(R.drawable.share_icon_control_normal_24dp)
        share.scaleType = ImageView.ScaleType.CENTER
        share.contentDescription = getString(R.string.share)
        share.setColorFilter(color)
        share.setOnClickListener { listener.shareFile(currentFile) }
        for (button in listOf<View>(open, share)) {
            button.isFocusable = true
            button.background = context.getDrawableByAttr(
                androidx.appcompat.R.attr.selectableItemBackgroundBorderless
            )
        }
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        val row = LinearLayout(context)
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(4), dp(4), dp(4), dp(4))
        row.addView(open, LinearLayout.LayoutParams(wrap, dp(48)))
        row.addView(share, LinearLayout.LayoutParams(dp(56), dp(48)))
        bar.cornerRadius = dp(BAR_HEIGHT_DP / 2).toFloat()
        GlassStyle.applyNav(bar, binding.previewPager)
        bar.bevelWidth = 14 * density
        bar.refractionHeight = 18 * density
        GlassStyle.lift(bar)
        GlassStyle.applyLightBubble(bar, dp(BAR_HEIGHT_DP / 2).toFloat())
        bar.addView(row, FrameLayout.LayoutParams(wrap, ViewGroup.LayoutParams.MATCH_PARENT))
        binding.previewBody.addView(
            bar, FrameLayout.LayoutParams(
                wrap, dp(BAR_HEIGHT_DP), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            )
        )
        actionBar = bar
    }

    /** Runs while the sheet is being measured, before its contents are. */
    private fun onBottomInsetChanged(pager: ViewPager2, adapter: PageAdapter, inset: Int) {
        val density = resources.displayMetrics.density
        var covered = inset
        actionBar?.let { bar ->
            val margin = inset + (BAR_MARGIN_DP * density).roundToInt()
            val layoutParams = bar.layoutParams as FrameLayout.LayoutParams
            if (layoutParams.bottomMargin != margin) {
                layoutParams.bottomMargin = margin
                bar.layoutParams = layoutParams
            }
            covered = margin + (BAR_HEIGHT_DP * density).roundToInt()
        }
        adapter.scrollPaddingBottom = covered
        val pages = pager.recyclerView
        for (index in 0 until pages.childCount) {
            (pages.getChildAt(index) as? PreviewContentView)?.scrollPaddingBottom = covered
        }
    }

    fun isShowing(file: FileItem): Boolean = currentFile.path == file.path

    /** Closes the preview and opens [file] instead. */
    fun openFile(file: FileItem) {
        val target = listener
        dismissAllowingStateLoss()
        target.openFile(file)
    }

    private fun toggleActionBar() {
        actionBar?.let { setActionBarShown(it.visibility != View.VISIBLE) }
    }

    private fun setActionBarShown(shown: Boolean) {
        val bar = actionBar ?: return
        bar.animate().cancel()
        if (shown) {
            bar.visibility = View.VISIBLE
            bar.animate().alpha(1f).setDuration(150).withEndAction(null).start()
        } else {
            bar.animate().alpha(0f).setDuration(150)
                .withEndAction { bar.visibility = View.INVISIBLE }
                .start()
        }
    }

    companion object {
        private const val BAR_HEIGHT_DP = 56
        private const val BAR_MARGIN_DP = 16

        /**
         * Without [hasActions] there is only the preview, for when files are being picked.
         * [tappedAt] is the uptime of the tap that asked for it, which may turn out to be the
         * first of a double tap; the sheet does not wait to find out.
         */
        fun show(file: FileItem, hasActions: Boolean, fragment: Fragment, tappedAt: Long = 0) {
            PreviewDialogFragment().putArgs(Args(file, hasActions, tappedAt)).show(fragment)
        }
    }

    @Parcelize
    class Args(
        val file: FileItem,
        val hasActions: Boolean,
        val tappedAt: Long
    ) : ParcelableArgs

    interface Listener {
        /** The files of the folder in the order they are shown. */
        val previewFiles: List<FileItem>

        fun openFile(file: FileItem)
        fun shareFile(file: FileItem)
    }

    // Too much for a saved state; after process death only the first file is left.
    class PreviewViewModel : ViewModel() {
        var files: List<FileItem> = emptyList()
        var position = 0
    }

    private class PageAdapter(
        private val files: List<FileItem>,
        private val scope: CoroutineScope,
        private val onPlay: ((FileItem) -> Unit)?,
        private val onTap: () -> Unit
    ) : RecyclerView.Adapter<PageAdapter.ViewHolder>() {
        class ViewHolder(val content: PreviewContentView) : RecyclerView.ViewHolder(content)

        var scrollPaddingBottom = 0

        override fun getItemCount(): Int = files.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val content = PreviewContentView(parent.context)
            content.layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
            content.onPlay = onPlay
            content.onTap = onTap
            return ViewHolder(content)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            holder.content.scrollPaddingBottom = scrollPaddingBottom
            holder.content.bind(files[position], scope)
        }

        override fun onViewRecycled(holder: ViewHolder) {
            holder.content.clear()
        }
    }
}
