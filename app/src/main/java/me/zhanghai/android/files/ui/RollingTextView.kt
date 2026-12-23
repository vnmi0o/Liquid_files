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
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.TextUtils
import android.util.AttributeSet
import android.view.animation.LinearInterpolator
import android.widget.TextView
import androidx.annotation.RequiresApi
import androidx.appcompat.widget.AppCompatTextView
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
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
    /**
     * A digit or a word: a window on its whole [line], so that it is shaped and placed exactly as at
     * rest. Across it is placed in the parent, as the view may resize or move.
     */
    private class Glyph(
        val text: String,
        val line: StaticLayout,
        val lineOffset: Float,
        val clipLeft: Float,
        val clipRight: Float,
        var toX: Float,
        var toY: Float
    ) {
        var fromX = toX
        var fromY = toY
        var fromShift = 0f
        var toShift = 0f
        var fromAlpha = 1f
        var toAlpha = 1f

        /** A RenderNode, once it has rolled. */
        var node: Any? = null

        val isRolling: Boolean
            get() = fromShift != 0f || toShift != 0f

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
    /** The roll under way took over from one that had not finished. */
    private var isContinuing = false
    private var hasDrawn = false

    private val glyphPaint = TextPaint()
    private val path = Path()
    private val bounds = RectF()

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
        glyphPaint.set(paint)
        val lines = arrayOfNulls<StaticLayout>(layout.lineCount)
        fun glyph(start: Int, end: Int): Glyph {
            val line = layout.getLineForOffset(start)
            val lineStart = layout.getLineStart(line)
            val snapshot = lines[line]
                ?: snapshotOf(layout, text, line).also { lines[line] = it }
            // The selection knows where text is on screen in any direction.
            path.rewind()
            layout.getSelectionPath(start, end, path)
            path.computeBounds(bounds, true)
            val origin = layout.getPrimaryHorizontal(lineStart) - snapshot.getPrimaryHorizontal(0)
            // Ink may reach out of its advance, which only the ends of a line have room for.
            val clipLeft = if (bounds.left <= layout.getLineLeft(line) + 1.5f) -textSize else 0f
            val clipRight = bounds.width() +
                if (bounds.right >= layout.getLineRight(line) - 1.5f) textSize else 0f
            return Glyph(
                text.substring(start, end), snapshot, origin - bounds.left, clipLeft, clipRight,
                x + bounds.left, (y + layout.getLineBaseline(line)).toFloat()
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

    private fun snapshotOf(layout: Layout, text: String, line: Int): StaticLayout {
        val lineText = text.substring(layout.getLineStart(line), layout.getLineVisibleEnd(line))
        val width = ceil(Layout.getDesiredWidth(lineText, glyphPaint) + textSize).toInt()
        return StaticLayout.Builder
            .obtain(lineText, 0, lineText.length, glyphPaint, width)
            .setIncludePad(false)
            .setTextDirection(
                if (layout.getParagraphDirection(line) == Layout.DIR_RIGHT_TO_LEFT) {
                    TextDirectionHeuristics.RTL
                } else {
                    TextDirectionHeuristics.LTR
                }
            )
            .build()
    }

    private fun rollTo(next: List<Group>) {
        val oldTexts = groups.map { it.text }
        val newTexts = next.map { it.text }
        val matches = RollingText.match(oldTexts, newTexts)
        val directions = RollingText.directions(oldTexts, newTexts, matches)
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
            val direction = directions[index].toFloat()
            // Numbers line up at their last digits.
            val offset = previous.glyphs.size - group.glyphs.size
            val kept = RollingText.kept(
                previous.glyphs.map { it.text }, group.glyphs.map { it.text }
            )
            for ((glyphIndex, glyph) in group.glyphs.withIndex()) {
                val before = previous.glyphs.getOrNull(glyphIndex + offset)
                if (before == null) {
                    glyph.enter(direction)
                } else if (kept[glyphIndex] >= 0) {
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
        isContinuing = animator.isStarted
        moveTo(0f)
        animator.cancel()
        animator.duration = if (isContinuing) CONTINUED_DURATION_MILLIS else DURATION_MILLIS
        animator.start()
    }

    private fun moveTo(fraction: Float) {
        // What already moves must not stop to start again.
        val progress =
            if (isContinuing) RollingText.easeOut(fraction) else RollingText.ease(fraction)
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
        if (groups.isNotEmpty()) {
            groups = emptyList()
            leaving.clear()
            invalidate()
        }
    }

    private fun drawGlyphs(canvas: Canvas) {
        glyphPaint.set(paint)
        glyphPaint.color = currentTextColor
        canvas.save()
        canvas.translate(scrollX.toFloat(), scrollY.toFloat())
        for (group in groups) {
            for (glyph in group.glyphs) {
                drawGlyph(canvas, glyph)
            }
        }
        for (glyph in leaving) {
            drawGlyph(canvas, glyph)
        }
        canvas.restore()
    }

    private fun drawGlyph(canvas: Canvas, glyph: Glyph) {
        if (glyph.alpha < MIN_ALPHA) {
            return
        }
        val x = glyph.x - left
        val y = glyph.y + glyph.shift * textSize * TRAVEL_FRACTION
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && glyph.isRolling &&
            canvas.isHardwareAccelerated) {
            drawRolling(canvas, glyph, x, y)
        } else {
            glyphPaint.alpha = (Color.alpha(currentTextColor) * glyph.alpha).roundToInt()
            drawWindow(canvas, glyph, x, y)
        }
    }

    /** [x] is the left of the glyph, [y] its baseline. */
    private fun drawWindow(canvas: Canvas, glyph: Glyph, x: Float, y: Float) {
        canvas.save()
        canvas.translate(x, y)
        canvas.clipRect(glyph.clipLeft, -2 * textSize, glyph.clipRight, textSize)
        canvas.translate(glyph.lineOffset, -glyph.line.getLineBaseline(0).toFloat())
        glyph.line.draw(canvas)
        canvas.restore()
    }

    /**
     * A layer of its own moves by fractions of a pixel, where text drawn anew would snap to whole
     * ones, and takes a blur that follows the distance to its place without steps.
     */
    @RequiresApi(Build.VERSION_CODES.S)
    private fun drawRolling(canvas: Canvas, glyph: Glyph, x: Float, y: Float) {
        val node = glyph.node as? RenderNode ?: RenderNode("rollingText").apply {
            setUseCompositingLayer(true, null)
            clipToBounds = false
            glyph.node = this
        }
        // The layer sits on whole pixels across, the text within it keeps the fraction.
        val margin = ceil(textSize).toInt()
        val baseline = ceil(textSize * 1.6f)
        val layerX = floor(x) - margin
        val width = ceil(glyph.clipRight).toInt() + 2 * margin
        val height = (baseline + ceil(textSize * 0.8f)).toInt()
        node.setPosition(0, 0, width, height)
        val nodeCanvas = node.beginRecording(width, height)
        try {
            glyphPaint.alpha = Color.alpha(currentTextColor)
            drawWindow(nodeCanvas, glyph, x - layerX, baseline)
        } finally {
            node.endRecording()
        }
        node.translationX = layerX
        node.translationY = y - baseline
        node.alpha = glyph.alpha
        val radius = textSize * BLUR_FRACTION * abs(glyph.shift).coerceAtMost(1f)
        node.setRenderEffect(
            if (radius >= MIN_BLUR_RADIUS) {
                // Mostly along the way of the motion.
                RenderEffect.createBlurEffect(radius / 4, radius, Shader.TileMode.DECAL)
            } else {
                null
            }
        )
        canvas.drawRenderNode(node)
    }

    private companion object {
        const val DURATION_MILLIS = 400L
        const val CONTINUED_DURATION_MILLIS = 320L
        const val MIN_INTERVAL_MILLIS = 80L
        /** Of the text size. */
        const val TRAVEL_FRACTION = 0.6f
        const val BLUR_FRACTION = 0.14f
        const val MIN_BLUR_RADIUS = 0.5f
        const val MIN_ALPHA = 0.01f
    }
}
