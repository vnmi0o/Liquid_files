/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import me.zhanghai.android.files.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The used space as a rounded tube of category colours lying in a recessed track, with the free
 * share in the middle. The depth is made of gradients built once per size, so a frame costs a few
 * arcs and allocates nothing.
 */
class StorageRingView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {
    private val density = resources.displayMetrics.density
    private val blur = 3 * density
    private val drop = 2 * density

    private val shadowColor = ContextCompat.getColor(context, R.color.lf_ring_shadow)
    private val shadeColor = ContextCompat.getColor(context, R.color.lf_ring_shade)
    private val lightColor = ContextCompat.getColor(context, R.color.lf_ring_light)
    private val grooveColor = ContextCompat.getColor(context, R.color.lf_ring_groove)
    private val rimColor = ContextCompat.getColor(context, R.color.lf_ring_rim)

    private val trackPaint = strokePaint().apply {
        color = ContextCompat.getColor(context, R.color.ios_fill)
    }
    private val groovePaint = strokePaint()
    private val shadowPaint = strokePaint().apply { strokeCap = Paint.Cap.ROUND }
    private val arcPaint = strokePaint()
    private val tubePaint = strokePaint()
    private val capPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val capTubePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tipPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = ContextCompat.getColor(context, R.color.ios_label_primary)
        typeface = ResourcesCompat.getFont(context, R.font.inter_bold)
    }
    private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = ContextCompat.getColor(context, R.color.ios_label_secondary)
        typeface = ResourcesCompat.getFont(context, R.font.inter_regular)
    }

    private val bounds = RectF()
    private val shadowBounds = RectF()
    private var radius = 0f
    private var stroke = 0f
    private var capDegrees = 0f
    private var tipRadius = 0f

    // Segments as degrees clockwise from 12 o'clock: where the motion starts, ends and is now.
    private var fromStart = FloatArray(0)
    private var fromSweep = FloatArray(0)
    private var toStart = FloatArray(0)
    private var toSweep = FloatArray(0)
    private var shownStart = FloatArray(0)
    private var shownSweep = FloatArray(0)
    private var fromPercent = 0f
    private var toPercent = 0f
    private var shownPercent = 0f

    private var colors = IntArray(0)
    private var subText = ""
    private var hasData = false
    private val percentTexts = arrayOfNulls<String>(101)

    private val motion = StorageMotion(context, ::showProgress)

    /** [fractions] are shares of the whole ring, in the same order as [colors]. */
    fun setData(fractions: List<Double>, colors: IntArray, freePercent: Int, subText: String) {
        if (fractions.size != toSweep.size) {
            fromStart = FloatArray(fractions.size)
            fromSweep = FloatArray(fractions.size)
            toStart = FloatArray(fractions.size)
            toSweep = FloatArray(fractions.size)
            shownStart = FloatArray(fractions.size)
            shownSweep = FloatArray(fractions.size)
            hasData = false
        }
        this.colors = colors
        this.subText = subText
        var change = abs(freePercent - toPercent)
        toPercent = freePercent.toFloat()
        var end = 0f
        StorageMath.arcs(fractions, GAP_DEGREES).forEachIndexed { index, arc ->
            val start = if (arc != null) arc.startDegrees + 90f else end
            val sweep = arc?.sweepDegrees ?: 0f
            change = max(change, max(abs(start - toStart[index]), abs(sweep - toSweep[index])))
            toStart[index] = start
            toSweep[index] = sweep
            if (arc != null) {
                end = start + sweep + GAP_DEGREES
            }
        }
        if (!hasData) {
            hasData = true
            replay()
        } else if (change >= VISIBLE_CHANGE) {
            // From what is on screen, also in the middle of an earlier motion.
            shownStart.copyInto(fromStart)
            shownSweep.copyInto(fromSweep)
            fromPercent = shownPercent
            if (!motion.start(false)) {
                showProgress(1f)
            }
        } else if (!motion.isRunning) {
            showProgress(1f)
        }
        invalidate()
    }

    /** Fills the ring again from empty, for when the screen comes back. */
    fun replay() {
        if (!hasData) {
            return
        }
        fromStart.fill(0f)
        fromSweep.fill(0f)
        fromPercent = 0f
        showProgress(0f)
        if (!motion.start(true)) {
            showProgress(1f)
        }
    }

    private fun showProgress(progress: Float) {
        for (index in toSweep.indices) {
            shownStart[index] = fromStart[index] + (toStart[index] - fromStart[index]) * progress
            shownSweep[index] = fromSweep[index] + (toSweep[index] - fromSweep[index]) * progress
        }
        shownPercent = fromPercent + (toPercent - fromPercent) * progress
        invalidate()
    }

    override fun onDetachedFromWindow() {
        motion.cancel()
        showProgress(1f)
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(width, height, oldWidth, oldHeight)

        val size = min(width, height).toFloat()
        stroke = size * STROKE_FRACTION
        radius = size / 2 - stroke / 2 - blur - drop
        if (radius <= stroke) {
            return
        }
        val x = width / 2f
        val y = height / 2f
        bounds.set(x - radius, y - radius, x + radius, y + radius)
        shadowBounds.set(bounds)
        shadowBounds.offset(0f, drop)
        for (paint in arrayOf(trackPaint, groovePaint, arcPaint, tubePaint)) {
            paint.strokeWidth = stroke
        }
        shadowPaint.strokeWidth = stroke + blur
        capDegrees = (asin(stroke / 2 / radius) * 180 / PI).toFloat()
        tipRadius = stroke * 0.75f

        val inner = radius - stroke / 2
        val outer = radius + stroke / 2
        // Recessed: dark under the inner wall, a thin catch of light on the outer one.
        groovePaint.shader = ring(
            x, y, outer,
            intArrayOf(grooveColor, grooveColor, 0, 0, rimColor),
            floatArrayOf(
                0f, inner / outer, (inner + stroke * 0.45f) / outer,
                (outer - stroke * 0.18f) / outer, 1f
            )
        )
        // Raised: a light line along the middle, falling off into shade on both sides.
        val tube = ring(
            x, y, outer,
            intArrayOf(shadeColor, shadeColor, lightColor, 0x00FFFFFF, shadeColor),
            floatArrayOf(
                0f, inner / outer, (inner + stroke * 0.38f) / outer,
                (inner + stroke * 0.68f) / outer, 1f
            )
        )
        tubePaint.shader = tube
        capTubePaint.shader = tube
        val reach = outer + blur
        shadowPaint.shader = ring(
            x, y + drop, reach,
            intArrayOf(0, 0, shadowColor, shadowColor, 0),
            floatArrayOf(
                0f, (inner - blur / 2) / reach, (inner + stroke * 0.3f) / reach,
                (outer - stroke * 0.3f) / reach, 1f
            )
        )
        tipPaint.shader = ring(
            0f, 0f, tipRadius,
            intArrayOf(shadowColor, shadowColor, 0),
            floatArrayOf(0f, 0.55f, 1f)
        )

        val hole = 2 * inner
        textPaint.textSize = hole * 0.33f
        subPaint.textSize = hole * 0.17f
    }

    private fun ring(x: Float, y: Float, radius: Float, colors: IntArray, stops: FloatArray) =
        RadialGradient(x, y, radius, colors, stops, Shader.TileMode.CLAMP)

    override fun onDraw(canvas: Canvas) {
        if (radius <= stroke) {
            return
        }
        canvas.drawOval(bounds, trackPaint)
        canvas.drawOval(bounds, groovePaint)
        drawUsed(canvas)
        if (!hasData) {
            return
        }
        val x = width / 2f
        val baseline = height / 2f - (textPaint.descent() + textPaint.ascent()) / 2 -
            subPaint.textSize * 0.45f
        drawPercent(canvas, x, baseline)
        canvas.drawText(subText, x, baseline + subPaint.textSize * 1.25f, subPaint)
    }

    /** On the way from one percent to the next, the digits that change slide past each other. */
    private fun drawPercent(canvas: Canvas, x: Float, baseline: Float) {
        val shown = shownPercent.coerceIn(0f, 100f)
        val low = shown.toInt()
        val roll = ((shown - low - 0.25f) / 0.5f).coerceIn(0f, 1f)
        if (roll == 0f || roll == 1f) {
            canvas.drawText(percentText(if (roll == 0f) low else low + 1), x, baseline, textPaint)
            return
        }
        val from = percentText(low)
        val to = percentText(low + 1)
        val fromWidth = textPaint.measureText(from)
        var right = x + (fromWidth + (textPaint.measureText(to) - fromWidth) * roll) / 2
        val travel = textPaint.textSize * ROLL_FRACTION
        val alpha = textPaint.alpha
        // Both end in the percent sign; the longer one is the second.
        for (fromEnd in 1..to.length) {
            val toIndex = to.length - fromEnd
            val fromIndex = from.length - fromEnd
            val toAdvance = textPaint.measureText(to, toIndex, toIndex + 1)
            val fromAdvance =
                if (fromIndex >= 0) textPaint.measureText(from, fromIndex, fromIndex + 1) else 0f
            val advance = fromAdvance + (toAdvance - fromAdvance) * roll
            val center = right - advance / 2
            if (fromIndex >= 0 && from[fromIndex] == to[toIndex]) {
                canvas.drawText(to, toIndex, toIndex + 1, center, baseline, textPaint)
            } else {
                if (fromIndex >= 0) {
                    textPaint.alpha = (alpha * (1 - roll)).roundToInt()
                    canvas.drawText(
                        from, fromIndex, fromIndex + 1, center, baseline - travel * roll, textPaint
                    )
                }
                textPaint.alpha = (alpha * roll).roundToInt()
                canvas.drawText(
                    to, toIndex, toIndex + 1, center, baseline + travel * (1 - roll), textPaint
                )
                textPaint.alpha = alpha
            }
            right -= advance
        }
    }

    private fun percentText(percent: Int): String =
        percentTexts[percent] ?: "$percent%".also { percentTexts[percent] = it }

    private fun drawUsed(canvas: Canvas) {
        var first = -1
        var last = -1
        for (index in shownSweep.indices) {
            if (shownSweep[index] > MIN_DRAWN && index < colors.size) {
                if (first < 0) {
                    first = index
                }
                last = index
            }
        }
        if (first < 0) {
            return
        }
        val begin = shownStart[first]
        val end = shownStart[last] + shownSweep[last]
        // Only the two outer ends are round, and they stay inside the used share. A nearly full
        // ring has no room for them.
        val cap = if (end - begin < 360 - 2 * capDegrees) capDegrees else 0f
        val low = begin + cap
        val high = max(low, end - cap)
        canvas.drawArc(shadowBounds, low - 90, max(high - low, MIN_DRAWN), false, shadowPaint)
        if (cap > 0f) {
            drawCap(canvas, low, colors[first])
        }
        for (index in first..last) {
            val start = max(shownStart[index], low)
            val sweep = min(shownStart[index] + shownSweep[index], high) - start
            if (sweep > 0f) {
                arcPaint.color = colors[index]
                canvas.drawArc(bounds, start - 90, sweep, false, arcPaint)
                canvas.drawArc(bounds, start - 90, sweep, false, tubePaint)
            }
        }
        if (cap > 0f) {
            // The leading end casts a shadow ahead of itself.
            val ahead = (high + cap * 0.6f - 90) * DEGREES_TO_RADIANS
            canvas.save()
            canvas.translate(
                width / 2f + radius * cos(ahead), height / 2f + radius * sin(ahead)
            )
            canvas.drawCircle(0f, 0f, tipRadius, tipPaint)
            canvas.restore()
            drawCap(canvas, high, colors[last])
        }
    }

    private fun drawCap(canvas: Canvas, degrees: Float, color: Int) {
        val angle = (degrees - 90) * DEGREES_TO_RADIANS
        val x = width / 2f + radius * cos(angle)
        val y = height / 2f + radius * sin(angle)
        capPaint.color = color
        canvas.drawCircle(x, y, stroke / 2, capPaint)
        canvas.drawCircle(x, y, stroke / 2, capTubePaint)
    }

    private fun strokePaint() = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private companion object {
        const val STROKE_FRACTION = 0.125f
        const val GAP_DEGREES = 2f
        const val MIN_DRAWN = 0.05f
        const val VISIBLE_CHANGE = 0.5f
        const val ROLL_FRACTION = 0.6f
        const val DEGREES_TO_RADIANS = (PI / 180).toFloat()
    }
}
