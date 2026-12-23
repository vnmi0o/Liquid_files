/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filejob

import android.graphics.Outline
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.LifecycleOwner
import com.example.liquidglass.LiquidGlassView
import com.google.android.material.progressindicator.LinearProgressIndicator
import me.zhanghai.android.files.R
import me.zhanghai.android.files.adaptive.GlassStyle
import me.zhanghai.android.files.ui.RollingTextView
import me.zhanghai.android.files.util.getDrawableByAttr
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A small floating card with the running transfers: name, bar, count or bytes, and cancel. It sits
 * above the dock and the add button, covers only its own bounds so browsing goes on around it, and
 * goes away when the last transfer ends.
 */
class FileJobProgressCard private constructor(
    private val parent: ViewGroup,
    private val content: View
) {
    private val context = parent.context

    private val density = context.resources.displayMetrics.density

    private val rows = LinkedHashMap<Int, Row>()

    private val column = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(8), dp(4), dp(8))
        // Taps between the buttons must not reach the files underneath.
        isClickable = true
    }

    private val moreView = newTextView(DETAIL_SP).apply { visibility = View.GONE }

    private val view = LiquidGlassView(context).apply {
        val radius = dp(RADIUS_DP).toFloat()
        cornerRadius = radius
        GlassStyle.applyNav(this, content)
        bevelWidth = 14 * density
        refractionHeight = 18 * density
        enablePressEffect = false
        GlassStyle.lift(this)
        // [GlassStyle.lift] outlines a capsule; this is a card.
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, radius)
            }
        }
        GlassStyle.applyLightBubble(this, radius)
        addView(column, FrameLayout.LayoutParams(-1, -2))
        visibility = View.GONE
    }

    private var isShown = false

    private val renderRunnable = Runnable { render() }

    init {
        column.addView(moreView, LinearLayout.LayoutParams(-1, -2))
        parent.addView(
            view, FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        // The sidebar, rotation and window resizing all move the content.
        content.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (isShown) {
                view.post { updatePosition() }
            }
        }
    }

    private fun render() {
        parent.removeCallbacks(renderRunnable)
        val jobs = FileJobProgressStore.liveData.value.orEmpty()
        // Quick jobs finish before they are worth a card.
        val now = SystemClock.elapsedRealtime()
        val due = jobs.filter { now - it.startedAtMillis >= SHOW_DELAY_MILLIS }
        jobs.filter { now - it.startedAtMillis < SHOW_DELAY_MILLIS }
            .minOfOrNull { it.startedAtMillis }
            ?.let { parent.postDelayed(renderRunnable, it + SHOW_DELAY_MILLIS - now) }
        if (due.isEmpty()) {
            hide()
            return
        }
        val visible = due.take(MAX_ROWS)
        val visibleIds = visible.map { it.id }.toSet()
        val iterator = rows.entries.iterator()
        while (iterator.hasNext()) {
            val (id, row) = iterator.next()
            if (id !in visibleIds) {
                column.removeView(row.view)
                iterator.remove()
            }
        }
        for (job in visible) {
            val row = rows.getOrPut(job.id) {
                Row(job.id).also {
                    column.addView(it.view, column.indexOfChild(moreView))
                }
            }
            row.bind(job)
        }
        val more = due.size - visible.size
        moreView.visibility = if (more > 0) View.VISIBLE else View.GONE
        if (more > 0) {
            moreView.text = context.getString(R.string.lf_job_progress_more, more)
        }
        show()
    }

    private fun show() {
        updatePosition()
        if (isShown) {
            return
        }
        isShown = true
        view.animate().cancel()
        view.visibility = View.VISIBLE
        view.alpha = 0f
        view.translationY = dp(16).toFloat()
        view.animate().alpha(1f).translationY(0f).setDuration(SHOW_MILLIS).start()
    }

    private fun hide() {
        if (!isShown) {
            return
        }
        isShown = false
        view.animate().cancel()
        view.animate()
            .alpha(0f)
            .translationY(dp(16).toFloat())
            .setDuration(HIDE_MILLIS)
            .withEndAction { view.visibility = View.GONE }
            .start()
    }

    /**
     * Phones: centered above the dock and the add button. From 600dp: the end corner of the
     * content, above the add button.
     */
    private fun updatePosition() {
        if (content.width == 0) {
            return
        }
        val resources = context.resources
        val isCompact = resources.configuration.screenWidthDp < 600
        val margin = dp(16)
        val width = min(
            content.width - 2 * margin, dp(if (isCompact) MAX_WIDTH_DP else WIDE_WIDTH_DP)
        )
        val left = when {
            isCompact -> content.left + (content.width - width) / 2
            parent.layoutDirection == View.LAYOUT_DIRECTION_RTL -> content.left + margin
            else -> content.right - margin - width
        }
        val navigationBar = ViewCompat.getRootWindowInsets(parent)
            ?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
        val dock = if (isCompact) {
            resources.getDimensionPixelSize(R.dimen.pill_height) +
                resources.getDimensionPixelSize(R.dimen.pill_margin)
        } else {
            0
        }
        val bottom = navigationBar + dock + dp(ADD_BUTTON_CLEARANCE_DP)
        val params = view.layoutParams as FrameLayout.LayoutParams
        if (params.width == width && params.leftMargin == left && params.bottomMargin == bottom &&
            params.gravity == POSITION_GRAVITY) {
            return
        }
        params.width = width
        params.gravity = POSITION_GRAVITY
        params.leftMargin = left
        params.bottomMargin = bottom
        view.layoutParams = params
    }

    private fun newTextView(
        sizeSp: Float,
        textView: TextView = TextView(context)
    ): TextView = textView.apply {
        textSize = sizeSp
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        setTextColor(GlassStyle.glyphColor(this))
    }

    private fun dp(value: Int): Int = (value * density).roundToInt()

    private inner class Row(jobId: Int) {
        private val title = newTextView(TITLE_SP).apply {
            // Keeps both the file name and the destination readable.
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.MIDDLE
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }

        private val bar = LinearProgressIndicator(context).apply {
            isIndeterminate = true
            max = BAR_MAX
            trackThickness = dp(4)
            trackCornerRadius = dp(2)
        }

        private val detail =
            newTextView(DETAIL_SP, RollingTextView(context)).apply { alpha = 0.7f }

        private val cancelButton = ImageView(context).apply {
            setImageResource(R.drawable.close_icon_control_normal_24dp)
            setColorFilter(GlassStyle.glyphColor(this))
            scaleType = ImageView.ScaleType.CENTER
            isFocusable = true
            background = context.getDrawableByAttr(
                androidx.appcompat.R.attr.selectableItemBackgroundBorderless
            )
            setOnClickListener { FileJobProgressStore.cancel(jobId) }
        }

        val view = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(4))
            val texts = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(title, LinearLayout.LayoutParams(-1, -2))
                addView(
                    bar,
                    LinearLayout.LayoutParams(-1, -2).apply {
                        topMargin = dp(6)
                        bottomMargin = dp(4)
                    }
                )
                addView(detail, LinearLayout.LayoutParams(-1, -2))
            }
            addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
            addView(cancelButton, LinearLayout.LayoutParams(dp(48), dp(48)))
        }

        fun bind(job: FileJobProgress) {
            if (title.text.toString() != job.title.toString()) {
                title.text = job.title
                cancelButton.contentDescription =
                    context.getString(R.string.lf_job_progress_cancel_description, job.title)
            }
            detail.text = if (job.isCancelling) {
                context.getString(R.string.lf_job_progress_cancelling)
            } else {
                FileJobProgressText.detail(
                    job.fraction, job.detail, context.resources.configuration.locales[0]
                )
            }
            detail.visibility = if (detail.text.isNullOrEmpty()) View.GONE else View.VISIBLE
            cancelButton.isEnabled = !job.isCancelling
            cancelButton.alpha = if (job.isCancelling) 0.4f else 1f
            val fraction = job.fraction
            if (fraction != null) {
                bar.setProgressCompat((fraction * BAR_MAX).roundToInt(), true)
            } else if (!bar.isIndeterminate) {
                // The indicator refuses to become indeterminate while it is visible.
                bar.visibility = View.INVISIBLE
                bar.isIndeterminate = true
                bar.visibility = View.VISIBLE
            }
        }
    }

    companion object {
        private const val SHOW_DELAY_MILLIS = 600L
        private const val SHOW_MILLIS = 200L
        private const val HIDE_MILLIS = 140L
        private const val MAX_ROWS = 2
        private const val BAR_MAX = 1000
        private const val RADIUS_DP = 24
        private const val MAX_WIDTH_DP = 480
        private const val WIDE_WIDTH_DP = 360
        // The add button or the paste bubble (up to 72dp above the dock) and a gap.
        private const val ADD_BUTTON_CLEARANCE_DP = 80
        private const val TITLE_SP = 14f
        private const val DETAIL_SP = 12f
        private const val POSITION_GRAVITY = Gravity.BOTTOM or Gravity.LEFT

        /**
         * Adds the card to [parent], a FrameLayout that holds [content], for as long as [owner]
         * lives.
         */
        fun attach(owner: LifecycleOwner, parent: ViewGroup, content: View) {
            val card = FileJobProgressCard(parent, content)
            FileJobProgressStore.liveData.observe(owner) { card.render() }
        }
    }
}
