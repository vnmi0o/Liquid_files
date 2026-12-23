/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import me.zhanghai.android.files.R
import kotlin.math.abs
import kotlin.math.max

/** The ring's categories as one bar: raised colours in a recessed track. */
class SegmentedBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {
    private val gap = 1.5f * resources.displayMetrics.density
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.ios_fill)
    }
    private val groovePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glossPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clip = Path()
    private val rect = RectF()

    private var from = FloatArray(0)
    private var to = FloatArray(0)
    private var shown = FloatArray(0)
    private var colors = IntArray(0)
    private var hasData = false

    private val motion = StorageMotion(context, ::showProgress)

    /** [fractions] are shares of the whole bar; what is left over shows as the track. */
    fun setData(fractions: List<Double>, colors: IntArray) {
        if (fractions.size != to.size) {
            from = FloatArray(fractions.size)
            to = FloatArray(fractions.size)
            shown = FloatArray(fractions.size)
            hasData = false
        }
        this.colors = colors
        var change = 0f
        fractions.forEachIndexed { index, fraction ->
            val value = fraction.coerceIn(0.0, 1.0).toFloat()
            change = max(change, abs(value - to[index]))
            to[index] = value
        }
        if (!hasData) {
            hasData = true
            replay()
        } else if (change >= VISIBLE_CHANGE) {
            shown.copyInto(from)
            if (!motion.start(false)) {
                showProgress(1f)
            }
        } else if (!motion.isRunning) {
            showProgress(1f)
        }
        invalidate()
    }

    /** Fills the bar again from empty, for when the screen comes back. */
    fun replay() {
        if (!hasData) {
            return
        }
        from.fill(0f)
        showProgress(0f)
        if (!motion.start(true)) {
            showProgress(1f)
        }
    }

    private fun showProgress(progress: Float) {
        for (index in to.indices) {
            shown[index] = from[index] + (to[index] - from[index]) * progress
        }
        invalidate()
    }

    override fun onDetachedFromWindow() {
        motion.cancel()
        showProgress(1f)
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(width, height, oldWidth, oldHeight)

        rect.set(0f, 0f, width.toFloat(), height.toFloat())
        clip.reset()
        clip.addRoundRect(rect, height / 2f, height / 2f, Path.Direction.CW)
        val shade = ContextCompat.getColor(context, R.color.lf_ring_shade)
        groovePaint.shader = vertical(
            height, intArrayOf(ContextCompat.getColor(context, R.color.lf_ring_groove), 0, 0),
            floatArrayOf(0f, 0.55f, 1f)
        )
        glossPaint.shader = vertical(
            height,
            intArrayOf(ContextCompat.getColor(context, R.color.lf_ring_light), 0x00FFFFFF, shade),
            floatArrayOf(0.08f, 0.5f, 1f)
        )
    }

    private fun vertical(height: Int, colors: IntArray, stops: FloatArray) =
        LinearGradient(0f, 0f, 0f, height.toFloat(), colors, stops, Shader.TileMode.CLAMP)

    override fun onDraw(canvas: Canvas) {
        canvas.save()
        canvas.clipPath(clip)
        canvas.drawRect(rect, trackPaint)
        canvas.drawRect(rect, groovePaint)
        val mirrored = layoutDirection == LAYOUT_DIRECTION_RTL
        var x = 0f
        for (index in shown.indices) {
            val length = shown[index] * width
            if (length > 0f && index < colors.size) {
                val end = x + max(length - gap, 1f)
                val left = if (mirrored) width - end else x
                val right = if (mirrored) width - x else end
                fillPaint.color = colors[index]
                canvas.drawRect(left, 0f, right, height.toFloat(), fillPaint)
                canvas.drawRect(left, 0f, right, height.toFloat(), glossPaint)
            }
            x += length
        }
        canvas.restore()
    }

    private companion object {
        const val VISIBLE_CHANGE = 0.002f
    }
}
