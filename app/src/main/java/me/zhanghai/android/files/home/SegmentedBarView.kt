/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import me.zhanghai.android.files.R

class SegmentedBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {
    private val gap = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clip = Path()
    private val rect = RectF()
    private val trackColor = ContextCompat.getColor(context, R.color.ios_fill)
    private var fractions: List<Double> = emptyList()
    private var colors: IntArray = IntArray(0)

    /** [fractions] are shares of the whole bar; what is left over shows as the track. */
    fun setData(fractions: List<Double>, colors: IntArray) {
        this.fractions = fractions
        this.colors = colors
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val radius = height / 2f
        rect.set(0f, 0f, width.toFloat(), height.toFloat())
        clip.reset()
        clip.addRoundRect(rect, radius, radius, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clip)
        paint.color = trackColor
        canvas.drawRect(rect, paint)
        var x = 0f
        fractions.forEachIndexed { index, fraction ->
            val w = (fraction.coerceIn(0.0, 1.0) * width).toFloat()
            if (w > 0f && index < colors.size) {
                paint.color = colors[index]
                canvas.drawRect(x, 0f, x + maxOf(w - gap, 1f), height.toFloat(), paint)
            }
            x += w
        }
        canvas.restore()
    }
}
