/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.sync

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.os.Build
import android.provider.Settings
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.content.ContextCompat
import me.zhanghai.android.files.R
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * A file on its way: its name, and a bar that glides between Syncthing's reports. When the file is
 * done the bar gathers under the icon, bends into a ring, the ring fills and a check is drawn.
 */
class SyncTransferView(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val scaledDensity = density * resources.configuration.fontScale

    private fun dp(value: Float) = value * density

    private val namePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 15 * scaledDensity
        color = ContextCompat.getColor(context, R.color.ios_label_primary)
    }
    private val detailPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 13 * scaledDensity
        color = ContextCompat.getColor(context, R.color.ios_label_secondary)
    }
    private val green = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = GREEN
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = detailPaint.color
        alpha = 50
        strokeCap = Paint.Cap.ROUND
        strokeWidth = dp(4f)
    }
    private val path = Path()
    private val part = Path()
    private val measure = PathMeasure()
    private val oval = RectF()

    var name = ""

    /** The finish removes the row itself, so nothing else may. */
    val isFinishing: Boolean
        get() = finish != null

    private var detail = ""
    private var shown = 0f
    private var glide: ValueAnimator? = null
    private var finish: ValueAnimator? = null
    private var finishTime = -1f

    fun update(name: String, detail: String, fraction: Float) {
        this.name = name
        this.detail = detail
        contentDescription = "$name, $detail ${(fraction * 100).roundToInt()}%"
        if (finish != null) {
            return
        }
        glide?.cancel()
        if (!areAnimationsEnabled(context) || fraction < shown) {
            shown = fraction
            invalidate()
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

    /** Plays the finish, then folds the row away and calls [onGone]. */
    fun finish(onGone: () -> Unit) {
        if (finish != null) {
            return
        }
        glide?.cancel()
        contentDescription = "$name, 100%"
        if (!areAnimationsEnabled(context)) {
            onGone()
            return
        }
        val start = shown
        finish = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = FINISH_MILLIS
            interpolator = LinearInterpolator()
            addUpdateListener {
                finishTime = it.animatedValue as Float
                // Whatever was still missing is filled in as the bar sets off.
                shown = start + (1 - start) * (finishTime / GATHER).coerceAtMost(1f)
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    fold(onGone)
                }
            })
            start()
        }
    }

    private fun fold(onGone: () -> Unit) {
        val full = height
        ValueAnimator.ofInt(full, 0).apply {
            duration = FOLD_MILLIS
            addUpdateListener {
                layoutParams = layoutParams.apply { height = it.animatedValue as Int }
                alpha = (it.animatedValue as Int).toFloat() / full
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    onGone()
                }
            })
            start()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val height = dp(30f) + namePaint.fontSpacing + detailPaint.fontSpacing
        setMeasuredDimension(
            MeasureSpec.getSize(widthMeasureSpec), height.roundToInt().coerceAtLeast(dp(56f).toInt())
        )
    }

    override fun onDraw(canvas: Canvas) {
        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        canvas.save()
        if (rtl) {
            canvas.scale(-1f, 1f, width / 2f, 0f)
        }
        val iconX = dp(32f)
        val iconY = height / 2f
        val textStart = dp(60f)
        val textEnd = width - dp(16f)
        val barY = height - dp(11f)
        val time = finishTime
        if (time < 0) {
            green.style = Paint.Style.STROKE
            green.strokeWidth = dp(2f)
            drawFile(canvas, iconX, iconY)
            canvas.drawLine(textStart, barY, textEnd, barY, track)
            if (shown > 0) {
                green.strokeWidth = dp(4f)
                canvas.drawLine(textStart, barY, textStart + (textEnd - textStart) * shown, barY, green)
            }
        } else {
            drawFinish(canvas, time, iconX, iconY, textStart, textStart + (textEnd - textStart) * shown, barY)
        }
        canvas.restore()
        // Text is never mirrored, only placed on the other side.
        val available = textEnd - textStart
        val nameY = dp(8f) - namePaint.ascent()
        val detailY = nameY + namePaint.descent() - detailPaint.ascent() + dp(2f)
        drawText(canvas, name, namePaint, textStart, available, nameY, rtl)
        val percent = if (time < 0) "${(shown * 100).roundToInt()}%" else "100%"
        val line = if (detail.isEmpty()) percent else "$percent · $detail"
        drawText(canvas, line, detailPaint, textStart, available, detailY, rtl)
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
        val width = paint.measureText(shortened, 0, shortened.length)
        val x = if (rtl) this.width - start - width else start
        canvas.drawText(shortened, 0, shortened.length, x, y, paint)
    }

    private fun drawFile(canvas: Canvas, x: Float, y: Float) {
        val stroke = green.color
        green.color = detailPaint.color
        path.rewind()
        path.moveTo(x - dp(8f), y - dp(11f))
        path.lineTo(x + dp(2f), y - dp(11f))
        path.lineTo(x + dp(8f), y - dp(5f))
        path.lineTo(x + dp(8f), y + dp(11f))
        path.lineTo(x - dp(8f), y + dp(11f))
        path.close()
        canvas.drawPath(path, green)
        green.color = stroke
    }

    private fun drawFinish(
        canvas: Canvas,
        time: Float,
        iconX: Float,
        iconY: Float,
        barStart: Float,
        barEnd: Float,
        barY: Float
    ) {
        val radius = dp(13f)
        val circle = (2 * PI * radius).toFloat()
        green.style = Paint.Style.STROKE
        green.strokeWidth = dp(4f)
        // Short enough to lie under the icon without leaving the card or reaching the text.
        val gathered = dp(44f)
        if (time < GATHER) {
            // The bar shortens while it travels to just under the icon.
            val t = ease(time / GATHER)
            val length = mix(barEnd - barStart, gathered, t)
            val middle = mix((barStart + barEnd) / 2, iconX, t)
            val y = mix(barY, iconY + radius, t)
            canvas.drawLine(middle - length / 2, y, middle + length / 2, y, green)
            return
        }
        // A scale that squashes and settles once the check is there.
        if (time > SETTLE) {
            val t = (time - SETTLE) / (1 - SETTLE)
            val squash = (sin(t * 2 * PI) * (1 - t) * 0.18).toFloat()
            canvas.scale(1 + squash, 1 - squash, iconX, iconY)
        }
        if (time < BEND) {
            // An arc whose curve tightens: straight at first, a whole ring at last.
            val curve = ease((time - GATHER) / (BEND - GATHER))
            val length = mix(gathered, circle, curve)
            if (curve < 0.02f) {
                canvas.drawLine(
                    iconX - length / 2, iconY + radius, iconX + length / 2, iconY + radius, green
                )
                return
            }
            val bent = (length / (2 * PI * curve)).toFloat()
            val sweep = 360 * curve
            val bottom = iconY + radius
            oval.set(iconX - bent, bottom - 2 * bent, iconX + bent, bottom)
            canvas.drawArc(oval, 90 - sweep / 2, sweep.coerceAtMost(359.9f), false, green)
            return
        }
        canvas.drawCircle(iconX, iconY, radius, green)
        val filled = ease(((time - BEND) / (FILL - BEND)).coerceIn(0f, 1f))
        if (filled > 0) {
            green.style = Paint.Style.FILL
            canvas.drawCircle(iconX, iconY, radius * filled, green)
        }
        if (time < FILL) {
            return
        }
        path.rewind()
        path.moveTo(iconX - dp(6f), iconY)
        path.lineTo(iconX - dp(2f), iconY + dp(4.5f))
        path.lineTo(iconX + dp(6.5f), iconY - dp(4.5f))
        measure.setPath(path, false)
        part.rewind()
        val drawn = ease(((time - FILL) / (SETTLE - FILL)).coerceIn(0f, 1f))
        measure.getSegment(0f, measure.length * drawn, part, true)
        green.style = Paint.Style.STROKE
        green.strokeWidth = dp(3f)
        val color = green.color
        green.color = -0x1
        canvas.drawPath(part, green)
        green.color = color
    }

    private fun mix(from: Float, to: Float, t: Float) = from + (to - from) * t

    /** Slow at both ends, so that one step runs into the next. */
    private fun ease(t: Float) = t * t * (3 - 2 * t)

    companion object {
        private const val GREEN = -0xcb38a7 // #34C759
        private const val GLIDE_MILLIS = 4800L
        private const val FINISH_MILLIS = 1300L
        private const val FOLD_MILLIS = 220L
        private const val GATHER = 0.25f
        private const val BEND = 0.45f
        private const val FILL = 0.62f
        private const val SETTLE = 0.82f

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
