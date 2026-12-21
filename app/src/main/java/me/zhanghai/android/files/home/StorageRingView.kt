/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import me.zhanghai.android.files.R

class StorageRingView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {
    private val density = resources.displayMetrics.density
    private val strokePx = 10 * density
    private val bounds = RectF()
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokePx
        color = ContextCompat.getColor(context, R.color.ios_fill)
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokePx
    }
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

    private var arcs: List<Arc?> = emptyList()
    private var colors: IntArray = IntArray(0)
    private var centerText = ""
    private var subText = ""
    private var progress = 1f
    private var animator: ValueAnimator? = null
    private var hasShownData = false

    /** [fractions] are shares of the whole ring, in the same order as [colors]. */
    fun setData(fractions: List<Double>, colors: IntArray, centerText: String, subText: String) {
        arcs = StorageMath.arcs(fractions, GAP_DEGREES)
        this.colors = colors
        this.centerText = centerText
        this.subText = subText
        if (!hasShownData) {
            hasShownData = true
            animateIn()
        }
        invalidate()
    }

    fun setCenterText(text: String) {
        if (text != centerText) {
            centerText = text
            invalidate()
        }
    }

    // Short sweep-in on the first data only; skipped when the system animations are off.
    private fun animateIn() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ValueAnimator.areAnimatorsEnabled()) {
            return
        }
        animator?.cancel()
        progress = 0f
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 500
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        progress = 1f
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val half = strokePx / 2
        bounds.set(half, half, width - half, height - half)
        canvas.drawOval(bounds, trackPaint)
        arcs.forEachIndexed { index, arc ->
            if (arc != null && index < colors.size) {
                arcPaint.color = colors[index]
                canvas.drawArc(bounds, arc.startDegrees, arc.sweepDegrees * progress, false, arcPaint)
            }
        }
        textPaint.textSize = width * 0.23f
        val mainY = height / 2f - (textPaint.descent() + textPaint.ascent()) / 2 - width * 0.05f
        canvas.drawText(centerText, width / 2f, mainY, textPaint)
        subPaint.textSize = width * 0.13f
        canvas.drawText(subText, width / 2f, mainY + width * 0.16f, subPaint)
    }

    private companion object {
        const val GAP_DEGREES = 3f
    }
}
