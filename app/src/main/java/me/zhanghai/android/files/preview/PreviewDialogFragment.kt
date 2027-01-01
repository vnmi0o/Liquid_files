/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.preview

import android.app.Dialog
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.SeekBar
import androidx.activity.ComponentDialog
import androidx.activity.addCallback
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.viewpager2.widget.ViewPager2
import java8.nio.file.Path
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.parcelize.Parcelize
import me.zhanghai.android.files.R
import me.zhanghai.android.files.adaptive.TouchedFiles
import me.zhanghai.android.files.databinding.LfPreviewSheetBinding
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.file.isApk
import me.zhanghai.android.files.file.loadFileItem
import me.zhanghai.android.files.filelist.name
import me.zhanghai.android.files.util.ParcelableArgs
import me.zhanghai.android.files.util.args
import me.zhanghai.android.files.util.isLightTheme
import me.zhanghai.android.files.util.putArgs
import me.zhanghai.android.files.util.show
import me.zhanghai.android.files.util.showToast
import me.zhanghai.android.files.util.viewModels
import java.io.IOException

/** A quick look at a file over the list it is in; swiping goes to the files next to it. */
class PreviewDialogFragment : AppCompatDialogFragment() {
    private val args by args<Args>()

    private val viewModel by viewModels { { PreviewViewModel() } }

    private val listener: Listener
        get() = parentFragment as? Listener ?: activity as? Listener
            ?: StandalonePreviewListener(requireActivity())

    private var binding: LfPreviewSheetBinding? = null

    private var actionBar: PreviewActionBar? = null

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
        // On compact windows the card is under both system bars, otherwise they lie over the
        // dimmed screen.
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        val isOverLightCard =
            resources.configuration.screenWidthDp < 600 && requireContext().isLightTheme
        controller.isAppearanceLightStatusBars = isOverLightCard
        controller.isAppearanceLightNavigationBars = isOverLightCard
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
        val adapter = PreviewPagesAdapter(
            viewLifecycleOwner.lifecycleScope, true, onPlay, ::toggleActionBar
        )
        adapter.submit(viewModel.files)
        adapter.setCurrentPage(viewModel.position)
        val pager = binding.previewPager
        pager.adapter = adapter
        pager.keepNeighbors()
        pager.setCurrentItem(viewModel.position, false)
        pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                viewModel.position = position
                adapter.setCurrentPage(position)
                // The pane behind may be playing the file swiped away from.
                AudioPreviewPlayer.onFileShown(currentFile.path)
                bindHeader(binding, currentFile)
                actionBar?.bind(currentFile)
                setActionBarShown(true)
            }
        })
        bindHeader(binding, currentFile)
        AudioPreviewPlayer.onFileShown(currentFile.path)
        if (args.hasActions) {
            addActionBar(binding)
        }
        val sheet = binding.previewSheet
        sheet.canDragContent = {
            pager.scrollState == ViewPager2.SCROLL_STATE_IDLE && adapter.canDragAway()
        }
        sheet.onBottomInsetChanged = { onBottomInsetChanged(adapter, it) }
        sheet.onDismissed = { dismissAllowingStateLoss() }
        if (savedInstanceState == null) {
            sheet.doubleTapDeadline = args.tappedAt + ViewConfiguration.getDoubleTapTimeout()
            sheet.onDoubleTap = {
                val file = currentFile
                openFile(file)
                !file.mimeType.isApk
            }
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
        actionBar = null

        super.onDestroyView()
    }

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
        // A focused progress bar takes the arrows itself.
        if ((keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) &&
            requireDialog().currentFocus is SeekBar) {
            return false
        }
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
        val bar = PreviewActionBar(
            requireContext(), binding.previewPager, PreviewActionBar.Actions(
                open = { openFile(it) },
                // Stays, to come back to when the installation is cancelled.
                install = { listener.installApk(it) },
                viewContents = {
                    val target = listener
                    dismissAllowingStateLoss()
                    target.viewApk(it)
                },
                share = { listener.shareFile(it) }
            )
        )
        bar.bind(currentFile)
        binding.previewBody.addView(bar, bar.newLayoutParams())
        actionBar = bar
    }

    /** Runs while the sheet is being measured, before its contents are. */
    private fun onBottomInsetChanged(adapter: PreviewPagesAdapter, inset: Int) {
        val bar = actionBar
        bar?.setBottomInset(inset)
        val covered = inset + (bar?.coveredHeight ?: 0)
        if (adapter.scrollPaddingBottom != covered) {
            adapter.scrollPaddingBottom = covered
        }
    }

    fun isShowing(file: FileItem): Boolean = currentFile.path == file.path

    /** Closes the preview and opens [file] instead; an app is only installed by its button. */
    fun openFile(file: FileItem) {
        if (file.mimeType.isApk) {
            return
        }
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
            bar.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(150)
                .withEndAction(null)
                .start()
        } else {
            bar.animate().alpha(0f).scaleX(0.92f).scaleY(0.92f).setDuration(150)
                .withEndAction { bar.visibility = View.INVISIBLE }
                .start()
        }
    }

    companion object {
        /**
         * Without [hasActions] there is only the preview, for when files are being picked.
         * [tappedAt] is the uptime of the tap that asked for it, which may turn out to be the
         * first of a double tap; the sheet does not wait to find out.
         */
        fun show(file: FileItem, hasActions: Boolean, fragment: Fragment, tappedAt: Long = 0) {
            TouchedFiles.record(file.path)
            PreviewDialogFragment().putArgs(Args(file, hasActions, tappedAt)).show(fragment)
        }

        /** For screens other than the file list; they may implement [Listener]. */
        fun show(path: Path, activity: FragmentActivity) {
            activity.lifecycleScope.launch {
                val file = try {
                    withContext(Dispatchers.IO) { path.loadFileItem() }
                } catch (e: IOException) {
                    e.printStackTrace()
                    activity.showToast(e.toString())
                    return@launch
                }
                val fragmentManager = activity.supportFragmentManager
                if (!fragmentManager.isStateSaved &&
                    fragmentManager.fragments.none { it is PreviewDialogFragment }) {
                    TouchedFiles.record(file.path)
                    PreviewDialogFragment().putArgs(Args(file, true, 0)).show(fragmentManager, null)
                }
            }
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
        fun installApk(file: FileItem)
        fun viewApk(file: FileItem)
    }

    // Too much for a saved state; after process death only the first file is left.
    class PreviewViewModel : ViewModel() {
        var files: List<FileItem> = emptyList()
        var position = 0
    }
}
