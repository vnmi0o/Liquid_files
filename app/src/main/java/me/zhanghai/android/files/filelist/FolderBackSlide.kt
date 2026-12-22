/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.view.animation.PathInterpolator
import androidx.activity.BackEventCompat
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.core.view.children
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.color.MaterialColors
import java8.nio.file.Path
import me.zhanghai.android.files.R
import me.zhanghai.android.files.adaptive.GlassStyle
import me.zhanghai.android.files.provider.archive.isArchivePath
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.ui.BackSlideDrawable
import me.zhanghai.android.files.ui.BackSlideMath
import me.zhanghai.android.files.ui.ListEnterMotion
import me.zhanghai.android.files.ui.ViewSnapshot
import me.zhanghai.android.files.util.Failure
import me.zhanghai.android.files.util.Loading
import me.zhanghai.android.files.util.Stateful
import me.zhanghai.android.files.util.Success
import me.zhanghai.android.files.util.valueCompat

/**
 * Going up a folder with a back swipe: the folder slides away under the finger over a still of its
 * parent, taken when the folder was opened. Only stills move. The live screen beneath changes
 * folder on release, exactly as it does without this, and shows again once its rows are ready.
 *
 * The system reports a swipe's progress from Android 14 on. Before that, and with animations off,
 * all of this does nothing.
 */
class FolderBackSlide(
    private val viewModelProvider: () -> FileListViewModel,
    private val shell: FileListShellDelegate,
    private val showFileList: () -> Unit
) {
    private enum class Phase { DRAGGING, LEAVING, RETURNING, WAITING }

    private class Slide(
        val path: Path,
        val parent: Path,
        val drawable: BackSlideDrawable,
        val startX: Float,
        val direction: Int
    ) {
        var phase = Phase.DRAGGING
    }

    private class Still(val bitmap: Bitmap, val showsHiddenFiles: Boolean)

    private val viewModel: FileListViewModel
        get() = viewModelProvider()

    private var page: View? = null
    private var titleBlock: View? = null
    private var list: RecyclerView? = null

    // Oldest first. Each is as large as the screen.
    private val stills = LinkedHashMap<Path, Still>()

    private var slide: Slide? = null
    private var animator: ValueAnimator? = null
    private var isNavigating = false
    private var isFileListOutdated = false

    /** Whether the stills hide the list, so that a spinner would only show up as they fade. */
    val isSliding: Boolean
        get() = slide.let { it != null && it.phase != Phase.WAITING }

    fun attach(root: View, owner: LifecycleOwner) {
        page = root.findViewById<View>(R.id.appBarLayout).parent as View
        titleBlock = root.findViewById(R.id.titleBlock)
        list = root.findViewById(R.id.recyclerView)
        owner.lifecycle.addObserver(object : DefaultLifecycleObserver {
            // A swipe cut off by leaving the screen is not always reported as cancelled.
            override fun onStop(owner: LifecycleOwner) {
                drop()
            }

            override fun onDestroy(owner: LifecycleOwner) {
                page = null
                titleBlock = null
                list = null
            }
        })
    }

    /** Call before going from the current folder into [target]. */
    fun onOpenFolder(target: Path) {
        if (!isEnabled()) {
            return
        }
        val path = viewModel.currentPath
        if (target == path || !(target.startsWith(path) || target.isArchivePath)) {
            return
        }
        if (slide?.phase == Phase.WAITING) {
            drop()
        }
        if (slide != null || viewModel.searchState.isSearching ||
            viewModel.fileListStateful !is Success) {
            stills.remove(path)
            return
        }
        for (row in list?.children.orEmpty()) {
            row.isPressed = false
            row.jumpDrawablesToCurrentState()
        }
        stills.remove(path)
        val bitmap = takeStill() ?: return
        stills[path] = Still(bitmap, Settings.FILE_LIST_SHOW_HIDDEN_FILES.valueCompat)
        while (stills.size > MAX_STILLS) {
            stills.remove(stills.keys.first())
        }
    }

    /** Folders will not look the same any more. */
    fun forgetStills() {
        stills.clear()
    }

    fun onStarted(event: BackEventCompat) {
        val page = page ?: return
        val path = viewModel.currentPath
        val parent = viewModel.parentPath
        if (!isEnabled() || parent == null || viewModel.searchState.isSearching ||
            viewModel.isSearchViewExpanded || shell.returnsToPreviousTab) {
            drop()
            return
        }
        // Going up again before the parent's rows are there: its still stands in for them.
        val shown = slide?.takeIf { it.parent == path }?.drawable?.behind
        removeSlide()
        val front = shown ?: takeStill()
        if (front == null) {
            drop()
            return
        }
        val isRtl = page.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val direction = BackSlideMath.direction(event.swipeEdge, isRtl)
        val drawable = BackSlideDrawable(
            front, findStill(parent), pageColor(page), direction,
            page.resources.displayMetrics.density
        )
        drawable.setBounds(0, 0, page.width, page.height)
        slide = Slide(path, parent, drawable, event.touchX, direction)
        page.overlay.add(drawable)
        onProgressed(event)
    }

    fun onProgressed(event: BackEventCompat) {
        val slide = slide?.takeIf { it.phase == Phase.DRAGGING } ?: return
        val width = slide.drawable.bounds.width()
        moveTo(
            slide,
            BackSlideMath.offset(
                event.progress, slide.startX, event.touchX, event.swipeEdge, slide.direction, width
            )
        )
    }

    fun onCancelled() {
        val slide = slide?.takeIf { it.phase == Phase.DRAGGING } ?: return
        slide.phase = Phase.RETURNING
        animate(slide, 0f)
    }

    /** Runs [navigate], which leaves the folder, and lets a swipe that led here finish. */
    fun onPressed(navigate: () -> Unit) {
        val slide = slide?.takeIf {
            it.phase == Phase.DRAGGING && it.path == viewModel.currentPath
        }
        if (slide == null) {
            drop()
            navigate()
            return
        }
        slide.phase = Phase.LEAVING
        isNavigating = true
        shell.skipsEnterMotion = true
        try {
            navigate()
        } finally {
            isNavigating = false
            shell.skipsEnterMotion = false
        }
        if (this.slide === slide) {
            animate(slide, slide.drawable.bounds.width().toFloat())
        }
    }

    /** Something else changed the folder: there is nothing left to slide back to. */
    fun onPathChanged() {
        if (!isNavigating) {
            drop()
        }
    }

    /**
     * True when the new contents should wait, because laying out rows would make the slide stutter.
     * The list is shown as soon as the slide ends. Loading passes, since it clears the old rows.
     */
    fun holdFileList(stateful: Stateful<*>): Boolean {
        isFileListOutdated = isSliding
        return isSliding && stateful !is Loading<*>
    }

    private fun animate(slide: Slide, target: Float) {
        val from = slide.drawable.offset
        val duration = BackSlideMath.settleMillis(from, target, slide.drawable.bounds.width())
        play(from, target, if (from == target) 0 else duration, { moveTo(slide, it) }) {
            slide.phase = Phase.WAITING
            releaseFileList()
            if (this.slide === slide) {
                waitForRows(slide, SystemClock.uptimeMillis() + WAIT_TIMEOUT_MS, 0)
            }
        }
    }

    /** The header moves a frame after the rows are laid out, so they have to be ready twice. */
    private fun waitForRows(slide: Slide, deadline: Long, readyFrames: Int) {
        val page = page
        if (this.slide !== slide || page == null) {
            return
        }
        if (readyFrames >= 2 || SystemClock.uptimeMillis() > deadline) {
            play(1f, 0f, FADE_MS, { slide.drawable.alpha = (it * 255).toInt() }) { drop() }
            return
        }
        page.postOnAnimation {
            waitForRows(slide, deadline, if (areRowsReady()) readyFrames + 1 else 0)
        }
    }

    private fun areRowsReady(): Boolean =
        when (viewModel.fileListStateful) {
            is Loading -> false
            is Failure -> true
            is Success -> list?.isLayoutRequested == false && !shell.isHeaderSyncPending
        }

    private fun moveTo(slide: Slide, offset: Float) {
        slide.drawable.offset = offset
        // The dock's glass shows what moves under it.
        GlassStyle.wakeAll()
    }

    private fun play(
        from: Float,
        to: Float,
        millis: Long,
        onUpdate: (Float) -> Unit,
        onEnd: () -> Unit
    ) {
        cancelAnimator()
        val next = ValueAnimator.ofFloat(from, to).apply {
            duration = millis
            interpolator = settleInterpolator
            addUpdateListener { onUpdate(it.animatedValue as Float) }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (animator === animation) {
                        animator = null
                        onEnd()
                    }
                }
            })
        }
        // Set first, because an animation without a duration can end right away.
        animator = next
        next.start()
    }

    private fun cancelAnimator() {
        val running = animator
        animator = null
        running?.cancel()
    }

    private fun drop() {
        removeSlide()
        releaseFileList()
    }

    private fun removeSlide() {
        cancelAnimator()
        slide?.let { page?.overlay?.remove(it.drawable) }
        slide = null
    }

    private fun releaseFileList() {
        if (isFileListOutdated) {
            isFileListOutdated = false
            showFileList()
        }
    }

    private fun takeStill(): Bitmap? {
        val page = page ?: return null
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return null
        }
        // Rows on their way in would be kept half visible.
        list?.let { ListEnterMotion.finish(it) }
        titleBlock?.let { ListEnterMotion.finish(it) }
        return ViewSnapshot.take(page, pageColor(page))
    }

    private fun findStill(path: Path): Bitmap? {
        val still = stills[path] ?: return null
        val page = page ?: return null
        return still.bitmap.takeIf {
            it.width == page.width && it.height == page.height &&
                still.showsHiddenFiles == Settings.FILE_LIST_SHOW_HIDDEN_FILES.valueCompat
        }
    }

    private fun pageColor(page: View): Int =
        MaterialColors.getColor(page, com.google.android.material.R.attr.colorSurface)

    @ChecksSdkIntAtLeast(api = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun isEnabled(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            ValueAnimator.areAnimatorsEnabled() && Settings.FILE_LIST_ANIMATION.valueCompat

    private companion object {
        const val MAX_STILLS = 3
        const val FADE_MS = 120L
        // After this a slow folder shows its loading state instead.
        const val WAIT_TIMEOUT_MS = 500L

        val settleInterpolator = PathInterpolator(0.2f, 0.8f, 0.2f, 1f)
    }
}
