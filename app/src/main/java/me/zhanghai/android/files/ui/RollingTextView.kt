/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.os.Build
import android.os.SystemClock
import android.text.Layout
import android.text.Spanned
import android.text.TextPaint
import android.text.TextUtils
import android.util.AttributeSet
import android.view.animation.LinearInterpolator
import android.widget.TextView
import androidx.annotation.RequiresApi
import androidx.appcompat.widget.AppCompatTextView
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Text whose numbers roll to their new value: digits that change slide past each other with a
 * motion blur, the rest stays or glides to its new place. Just set the text. It starts from what is
 * on screen, so updates can come at any speed, and what the view reports as its text is always the
 * latest. Styled, shortened and off-screen texts, and those without a number, change at once.
 *
 * Not for compound drawables, which are not drawn during the motion.
 */
class RollingTextView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = android.R.attr.textViewStyle
) : AppCompatTextView(context, attrs, defStyleAttr) {
    /** A digit or a word. Across it is placed in the parent, as the view may resize or move. */
    private class Glyph(val text: String, val isRtl: Boolean, var toX: Float, var toY: Float) {
        var fromX = toX
        var fromY = toY
        var fromShift = 0f
        var toShift = 0f
        var fromAlpha = 1f
        var toAlpha = 1f

        var x = toX
        var y = toY
        var shift = 0f
        var alpha = 1f

        fun moveTo(progress: Float) {
            x = fromX + (toX - fromX) * progress
            y = fromY + (toY - fromY) * progress
            shift = fromShift + (toShift - fromShift) * progress
            alpha = fromAlpha + (toAlpha - fromAlpha) * progress
        }

        fun enter(shift: Float) {
            fromShift = shift
            fromAlpha = 0f
        }

        fun continueFrom(other: Glyph) {
            fromX = other.x
            fromY = other.y
            fromShift = other.shift
            fromAlpha = other.alpha
        }

        fun leave(shift: Float) {
            continueFrom(this)
            toX = x
            toY = y
            toShift = shift
            toAlpha = 0f
        }
    }

    private class Group(val text: String, val isNumber: Boolean, val glyphs: List<Glyph>)

    private var groups = emptyList<Group>()
    private val leaving = mutableListOf<Glyph>()

    /** The text or its place has changed since [groups] were last sent somewhere. */
    private var isPending = false
    private var lastRollTime = 0L
    private var hasDrawn = false

    private val glyphPaint = TextPaint()
    private val path = Path()
    private val bounds = RectF()
    private var blur: Any? = null

    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = DURATION_MILLIS
        interpolator = LinearInterpolator()
        addUpdateListener {
            if (it.animatedFraction >= 1f) {
                finish()
            } else {
                moveTo(it.animatedFraction)
                invalidate()
            }
        }
    }

    // The super constructor already sets the text, when none of the above exists.
    private var isReady = false

    init {
        isReady = true
    }

    override fun setText(text: CharSequence?, type: TextView.BufferType?) {
        if (isReady && !TextUtils.equals(text, this.text)) {
            if (canRollTo(text)) {
                if (groups.isEmpty()) {
                    groups = layout?.let { groupsOf(it) }.orEmpty()
                }
                isPending = groups.isNotEmpty()
            } else {
                finish()
            }
        }
        super.setText(text, type)
    }

    private fun canRollTo(text: CharSequence?): Boolean {
        val old = this.text
        return hasDrawn && isShown && text != null && text !is Spanned && old !is Spanned &&
            RollingText.hasNumber(text) && RollingText.hasNumber(old)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)

        if (changed && groups.isNotEmpty()) {
            isPending = true
        }
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)

        if (isReady && !isVisible) {
            hasDrawn = false
            finish()
        }
    }

    override fun onDetachedFromWindow() {
        finish()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        hasDrawn = true
        if (isPending) {
            val time = SystemClock.uptimeMillis()
            // Faster updates would never let a digit be seen; the latest one wins.
            if (!animator.isStarted || time - lastRollTime >= MIN_INTERVAL_MILLIS) {
                isPending = false
                val next = layout?.let { groupsOf(it) }
                if (next != null) {
                    lastRollTime = time
                    rollTo(next)
                } else {
                    finish()
                }
            }
        }
        if (groups.isEmpty()) {
            super.onDraw(canvas)
        } else {
            drawGlyphs(canvas)
        }
    }

    /** Null when the text is not shown in full. */
    private fun groupsOf(layout: Layout): List<Group>? {
        if (maxLines in 1 until layout.lineCount ||
            (0 until layout.lineCount).any { layout.getEllipsisCount(it) > 0 }) {
            return null
        }
        val text = layout.text.toString()
        val x = left + totalPaddingLeft - scrollX
        val y = totalPaddingTop - scrollY
        fun glyph(start: Int, end: Int): Glyph {
            // The selection knows where text is on screen in any direction.
            path.rewind()
            layout.getSelectionPath(start, end, path)
            path.computeBounds(bounds, true)
            val baseline = layout.getLineBaseline(layout.getLineForOffset(start))
            return Glyph(
                text.substring(start, end), layout.isRtlCharAt(start), x + bounds.left,
                (y + baseline).toFloat()
            )
        }
        return RollingText.tokens(text) {
            layout.isRtlCharAt(it) != layout.isRtlCharAt(it - 1) ||
                layout.getLineForOffset(it) != layout.getLineForOffset(it - 1)
        }.map { token ->
            Group(
                text.substring(token.start, token.end), token.isNumber,
                if (token.isNumber) {
                    (token.start until token.end).map { glyph(it, it + 1) }
                } else {
                    listOf(glyph(token.start, token.end))
                }
            )
        }
    }

    private fun rollTo(next: List<Group>) {
        val matches = RollingText.match(groups.map { it.text }, next.map { it.text })
        leaving.removeAll { it.alpha < MIN_ALPHA }
        for (glyph in leaving) {
            glyph.continueFrom(glyph)
        }
        for ((index, group) in next.withIndex()) {
            val previous = groups.getOrNull(matches[index])
            if (previous == null) {
                group.glyphs.forEach { it.enter(if (group.isNumber) 1f else 0f) }
                continue
            }
            val direction = if (group.isNumber &&
                RollingText.valueOf(group.text) < RollingText.valueOf(previous.text)) -1f else 1f
            // Numbers line up at their last digits.
            val offset = previous.glyphs.size - group.glyphs.size
            for ((glyphIndex, glyph) in group.glyphs.withIndex()) {
                val before = previous.glyphs.getOrNull(glyphIndex + offset)
                if (before == null) {
                    glyph.enter(direction)
                } else if (before.text == glyph.text) {
                    glyph.continueFrom(before)
                } else {
                    glyph.enter(direction)
                    glyph.fromX = before.x
                    glyph.fromY = before.y
                    before.leave(-direction)
                    before.toX = glyph.toX
                    before.toY = glyph.toY
                    leaving += before
                }
            }
            for (glyphIndex in 0 until offset) {
                leaving += previous.glyphs[glyphIndex].apply { leave(-direction) }
            }
        }
        for ((index, group) in groups.withIndex()) {
            if (index !in matches) {
                for (glyph in group.glyphs) {
                    glyph.leave(if (group.isNumber) -1f else 0f)
                    leaving += glyph
                }
            }
        }
        groups = next
        moveTo(0f)
        animator.cancel()
        animator.start()
    }

    private fun moveTo(fraction: Float) {
        // Sets off at full speed and lands softly.
        val remaining = 1f - fraction
        val progress = 1f - remaining * remaining * remaining
        for (group in groups) {
            for (glyph in group.glyphs) {
                glyph.moveTo(progress)
            }
        }
        for (glyph in leaving) {
            glyph.moveTo(progress)
        }
    }

    private fun finish() {
        animator.cancel()
        isPending = false
        blur = null
        if (groups.isNotEmpty()) {
            groups = emptyList()
            leaving.clear()
            invalidate()
        }
    }

    private fun drawGlyphs(canvas: Canvas) {
        glyphPaint.set(paint)
        glyphPaint.color = currentTextColor
        val canBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && canvas.isHardwareAccelerated
        canvas.save()
        canvas.translate(scrollX.toFloat(), scrollY.toFloat())
        drawLevel(canvas, if (canBlur) 0 else ALL_LEVELS)
        if (canBlur && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val layers = (blur as? Blur) ?: Blur(textSize * BLUR_FRACTION).also { blur = it }
            for (level in 1..BLUR_LEVELS) {
                layers.draw(canvas, level)
            }
        }
        canvas.restore()
    }

    private fun drawLevel(canvas: Canvas, level: Int) {
        for (group in groups) {
            for (glyph in group.glyphs) {
                drawGlyph(canvas, glyph, level)
            }
        }
        for (glyph in leaving) {
            drawGlyph(canvas, glyph, level)
        }
    }

    private fun drawGlyph(canvas: Canvas, glyph: Glyph, level: Int) {
        if (glyph.alpha < MIN_ALPHA || (level != ALL_LEVELS && level != levelOf(glyph))) {
            return
        }
        glyphPaint.alpha = (Color.alpha(currentTextColor) * glyph.alpha).roundToInt()
        canvas.drawTextRun(
            glyph.text, 0, glyph.text.length, 0, glyph.text.length, glyph.x - left,
            glyph.y + glyph.shift * textSize * TRAVEL_FRACTION, glyph.isRtl, glyphPaint
        )
    }

    /** Blurrier the further away from its place, in a few steps that share a layer each. */
    private fun levelOf(glyph: Glyph): Int =
        ceil(abs(glyph.shift) * BLUR_LEVELS - 0.1f).toInt().coerceIn(0, BLUR_LEVELS)

    private fun hasLevel(level: Int): Boolean =
        groups.any { group -> group.glyphs.any { levelOf(it) == level } } ||
            leaving.any { levelOf(it) == level }

    @RequiresApi(Build.VERSION_CODES.S)
    private inner class Blur(radius: Float) {
        // Mostly along the way of the motion.
        private val nodes = List(BLUR_LEVELS) {
            val levelRadius = radius * (it + 1) / BLUR_LEVELS
            RenderNode("rollingText").apply {
                setRenderEffect(
                    RenderEffect.createBlurEffect(
                        levelRadius / 4, levelRadius, Shader.TileMode.DECAL
                    )
                )
            }
        }

        fun draw(canvas: Canvas, level: Int) {
            if (!hasLevel(level)) {
                return
            }
            val node = nodes[level - 1]
            node.setPosition(0, 0, width, height)
            val nodeCanvas = node.beginRecording(width, height)
            try {
                drawLevel(nodeCanvas, level)
            } finally {
                node.endRecording()
            }
            canvas.drawRenderNode(node)
        }
    }

    private companion object {
        const val DURATION_MILLIS = 320L
        const val MIN_INTERVAL_MILLIS = 80L
        /** Of the text size. */
        const val TRAVEL_FRACTION = 0.6f
        const val BLUR_FRACTION = 0.16f
        const val BLUR_LEVELS = 4
        const val ALL_LEVELS = -1
        const val MIN_ALPHA = 0.01f
    }
}
