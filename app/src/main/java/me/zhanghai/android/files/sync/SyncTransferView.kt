/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.sync

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.os.Build
import android.provider.Settings
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import androidx.core.content.ContextCompat
import me.zhanghai.android.files.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * A file on its way: an arrow, its name and a bar that glides between Syncthing's reports. When the
 * file lands the bar gathers toward the arrow and bends into a ring, a disc grows in it, a check is
 * drawn and the row folds away, all on one clock.
 */
class SyncTransferView(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val scaledDensity = density * resources.configuration.fontScale
    private val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
        Configuration.UI_MODE_NIGHT_YES
    private val green = if (night) 0xFF30D158.toInt() else 0xFF248A3D.toInt()
    private val grey = if (night) 0x29FFFFFF else 0x1F000000

    private fun dp(value: Float) = value * density

    private val namePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 15 * scaledDensity
        color = ContextCompat.getColor(context, R.color.ios_label_primary)
    }
    private val detailPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 13 * scaledDensity
        color = ContextCompat.getColor(context, R.color.ios_label_secondary)
    }

    private fun stroke(width: Float, tint: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = dp(width)
        color = tint
    }

    private val trackPaint = stroke(4f, grey)
    private val linePaint = stroke(4f, green)
    private val arrowPaint = stroke(2.2f, green)
    private val tickPaint = stroke(2.6f, -0x1)
    private val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = grey }
    private val discPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = green }

    private val curve = Path()
    private val arrow = Path()
    private val tick = Path()
    private val drawnTick = Path()
    private val tickMeasure = PathMeasure()

    var name = ""

    /** The finish removes the row itself, so nothing else may. */
    val isFinishing: Boolean
        get() = arrival != null

    /** How much of the row's height is left: 1 until the arrival folds it away. */
    var unfolded = 1f
        private set

    private var detail = ""
    private var sending = false
    private var shown = 0f
    private var target = 0f
    private var glide: ValueAnimator? = null
    private var arrival: ValueAnimator? = null

    /** Milliseconds into the arrival, or negative while the file is on its way. */
    private var elapsed = -1f
    private var contentHeight = 0

    fun update(name: String, detail: String, sending: Boolean, fraction: Float) {
        this.name = name
        this.detail = detail
        this.sending = sending
        contentDescription = "$name, $detail, ${(fraction * 100).roundToInt()}%"
        invalidate()
        // Restarting a glide toward the same place would only slow it down.
        if (isFinishing || fraction == target) {
            return
        }
        target = fraction
        glide?.cancel()
        if (!areAnimationsEnabled(context) || fraction < shown) {
            shown = fraction
            return
        }
        glide = ValueAnimator.ofFloat(shown, fraction).apply {
            duration = GLIDE_MILLIS
            interpolator = LinearInterpolator()
            addUpdateListener {
                shown = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    /** Plays the arrival, folds the row away and calls [onGone]. */
    fun finish(onFold: () -> Unit, onGone: () -> Unit) {
        if (isFinishing) {
            return
        }
        glide?.cancel()
        contentDescription = "$name, 100%"
        if (!areAnimationsEnabled(context)) {
            onGone()
            return
        }
        val fullHeight = if (height > 0) height else measuredHeight
        elapsed = 0f
        arrival = ValueAnimator.ofFloat(0f, END).apply {
            duration = END.toLong()
            interpolator = LinearInterpolator()
            addUpdateListener {
                elapsed = it.animatedValue as Float
                if (elapsed > FOLD_START) {
                    unfolded = 1 - FOLD.getInterpolation(phase(FOLD_START, END - FOLD_START))
                    layoutParams = layoutParams.apply { height = (fullHeight * unfolded).toInt() }
                    alpha = unfolded
                    onFold()
                }
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    onGone()
                }
            })
            start()
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()

        arrival?.removeAllListeners()
        arrival?.cancel()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val height = dp(30f) + namePaint.fontSpacing + detailPaint.fontSpacing
        contentHeight = height.roundToInt().coerceAtLeast(dp(56f).toInt())
        // The fold asks for less than the content needs.
        setMeasuredDimension(
            MeasureSpec.getSize(widthMeasureSpec), resolveSize(contentHeight, heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        val iconX = dp(32f)
        val iconY = contentHeight / 2f
        val textStart = dp(60f)
        val textEnd = width - dp(16f)
        val barY = contentHeight - dp(11f)
        // Inside the ends, so that the round caps do not stick out.
        val lineStart = textStart + dp(2f)
        val lineWidth = textEnd - textStart - dp(4f)
        canvas.save()
        if (rtl) {
            canvas.scale(-1f, 1f, width / 2f, 0f)
        }
        if (elapsed < 0) {
            drawArrow(canvas, iconX, iconY, 0f)
            canvas.drawLine(lineStart, barY, lineStart + lineWidth, barY, trackPaint)
            if (shown > 0) {
                linePaint.strokeWidth = dp(4f)
                canvas.drawLine(lineStart, barY, lineStart + lineWidth * shown, barY, linePaint)
            }
        } else {
            val gone = EASE_IN.getInterpolation(phase(260f, 280f))
            if (gone < 1) {
                drawArrow(canvas, iconX, iconY, gone)
            }
            val time = phase(0f, 600f)
            bend(time, iconX, iconY, lineStart, lineWidth, barY)
            linePaint.strokeWidth = dp(4f - 1.5f * time)
            canvas.drawPath(curve, linePaint)
            drawCheck(canvas, iconX, iconY, rtl)
        }
        canvas.restore()

        // Text is never mirrored, only placed on the other side.
        val nameY = dp(8f) - namePaint.ascent()
        val detailY = nameY + namePaint.descent() - detailPaint.ascent() + dp(2f)
        var nameWidth = textEnd - textStart
        if (elapsed < 0) {
            val percent = "${(shown * 100).roundToInt()}%"
            val percentWidth = detailPaint.measureText(percent)
            drawText(
                canvas, percent, detailPaint, textEnd - percentWidth, percentWidth, nameY, rtl
            )
            nameWidth -= percentWidth + dp(8f)
        }
        drawText(canvas, name, namePaint, textStart, nameWidth, nameY, rtl)
        drawText(canvas, detail, detailPaint, textStart, textEnd - textStart, detailY, rtl)
    }

    private fun drawText(
        canvas: Canvas,
        text: String,
        paint: TextPaint,
        start: Float,
        available: Float,
        y: Float,
        rtl: Boolean
    ) {
        val shortened = TextUtils.ellipsize(text, paint, available, TextUtils.TruncateAt.MIDDLE)
        val textWidth = paint.measureText(shortened, 0, shortened.length)
        val x = if (rtl) width - start - textWidth else start
        canvas.drawText(shortened, 0, shortened.length, x, y, paint)
    }

    /** The grey circle with its arrow: up for sending, down for receiving. */
    private fun drawArrow(canvas: Canvas, x: Float, y: Float, gone: Float) {
        circlePaint.color = grey
        circlePaint.alpha = (circlePaint.alpha * (1 - gone)).toInt()
        arrowPaint.alpha = (255 * (1 - gone)).toInt()
        val up = if (sending) 1f else -1f
        arrow.rewind()
        arrow.moveTo(x, y + up * dp(5.5f))
        arrow.lineTo(x, y - up * dp(5.5f))
        arrow.moveTo(x - dp(4.5f), y - up * dp(1f))
        arrow.lineTo(x, y - up * dp(5.5f))
        arrow.lineTo(x + dp(4.5f), y - up * dp(1f))
        canvas.save()
        canvas.scale(1 - .8f * gone, 1 - .8f * gone, x, y)
        canvas.drawCircle(x, y, dp(13f), circlePaint)
        canvas.drawPath(arrow, arrowPaint)
        canvas.restore()
    }

    /**
     * The bar on its way to a ring. Every frame is an arc of one circle, its length shrinking to the
     * ring's circumference while its sweep grows to a full turn, so there is never a corner.
     */
    private fun bend(
        time: Float,
        iconX: Float,
        iconY: Float,
        lineStart: Float,
        lineWidth: Float,
        barY: Float
    ) {
        val radius = dp(10.5f)
        // Whatever was still missing is filled in as the bar sets off.
        val reach = shown + (1 - shown) * (1 - (1 - (time / .2f).coerceIn(0f, 1f)).pow(3))
        val gather = inOut((time / .7f).coerceIn(0f, 1f))
        val turn = inOut(((time - .3f) / .7f).coerceIn(0f, 1f))
        val length = lineWidth * reach * (1 - gather) + 2 * PI.toFloat() * radius * gather
        val sweep = 2 * PI.toFloat() * turn
        // The middle of the line, which ends up at the bottom of the ring.
        val middleX = (lineStart + length / 2) * (1 - turn) + iconX * turn
        val middleY = barY * (1 - turn) + (iconY + radius) * turn
        val arc = if (sweep > .001f) length / sweep else 0f
        curve.rewind()
        for (step in 0..CURVE_STEPS) {
            val along = step / CURVE_STEPS.toFloat() - .5f
            val x = if (arc > 0) middleX + arc * sin(along * sweep) else middleX + along * length
            val y = if (arc > 0) middleY - arc * (1 - cos(along * sweep)) else middleY
            if (step == 0) curve.moveTo(x, y) else curve.lineTo(x, y)
        }
    }

    /** The disc growing from the ring's centre, the check drawn on it, then a squash. */
    private fun drawCheck(canvas: Canvas, x: Float, y: Float, rtl: Boolean) {
        val grown = SPRING.getInterpolation(phase(500f, 340f))
        if (grown <= 0) {
            return
        }
        val squash = EASE_OUT.getInterpolation(phase(880f, 320f))
        canvas.save()
        canvas.scale(keyed(squash, 1f, 1.16f, .95f, 1f), keyed(squash, 1f, .9f, 1.05f, 1f), x, y)
        canvas.drawCircle(x, y, dp(12f) * grown, discPaint)
        val drawn = CHECK.getInterpolation(phase(640f, 280f))
        if (drawn > 0) {
            // A check is not mirrored.
            if (rtl) {
                canvas.scale(-1f, 1f, x, y)
            }
            tick.rewind()
            tick.moveTo(x - dp(4.8f), y + dp(.3f))
            tick.rLineTo(dp(3.3f), dp(3.5f))
            tick.rLineTo(dp(6.4f), dp(-7f))
            tickMeasure.setPath(tick, false)
            drawnTick.rewind()
            tickMeasure.getSegment(0f, tickMeasure.length * drawn, drawnTick, true)
            canvas.drawPath(drawnTick, tickPaint)
        }
        canvas.restore()
    }

    private fun phase(start: Float, length: Float) = ((elapsed - start) / length).coerceIn(0f, 1f)

    private fun inOut(t: Float) = if (t < .5f) 4 * t * t * t else 1 - (2 - 2 * t).pow(3) / 2

    /** Evenly spaced keyframes. */
    private fun keyed(t: Float, vararg values: Float): Float {
        val at = t * (values.size - 1)
        val index = at.toInt().coerceIn(0, values.size - 2)
        return values[index] + (values[index + 1] - values[index]) * (at - index)
    }

    companion object {
        /** Progress is reported about this often. */
        private const val GLIDE_MILLIS = 5000L
        private const val FOLD_START = 1500f
        private const val END = 1860f
        private const val CURVE_STEPS = 56
        private val SPRING = PathInterpolator(.34f, 1.56f, .5f, 1f)
        private val CHECK = PathInterpolator(.6f, 0f, .2f, 1f)
        private val EASE_IN = PathInterpolator(.42f, 0f, 1f, 1f)
        private val EASE_OUT = PathInterpolator(0f, 0f, .58f, 1f)
        private val FOLD = PathInterpolator(.5f, 0f, .1f, 1f)

        fun areAnimationsEnabled(context: Context): Boolean =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ValueAnimator.areAnimatorsEnabled()
            } else {
                Settings.Global.getFloat(
                    context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f
                ) != 0f
            }
    }
}
