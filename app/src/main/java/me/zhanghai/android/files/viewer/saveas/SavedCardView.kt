/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.viewer.saveas

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import me.zhanghai.android.files.R
import kotlin.math.min
import kotlin.math.roundToInt

/** A card in the middle of the screen: a green check that draws itself, and what was saved. */
class SavedCardView(context: Context) : FrameLayout(context) {
    private val check = CheckView(context)
    private val title = text(17f, R.color.lf_viewer_label_primary)
    private val name = text(14f, R.color.lf_viewer_label_secondary).apply {
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.MIDDLE
    }
    private val card = LinearLayout(context)

    init {
        card.orientation = LinearLayout.VERTICAL
        card.gravity = Gravity.CENTER_HORIZONTAL
        card.setPadding(dp(28), dp(28), dp(28), dp(24))
        card.background = GradientDrawable().apply {
            cornerRadius = dp(28).toFloat()
            setColor(ContextCompat.getColor(context, R.color.lf_viewer_popup_fill))
        }
        card.addView(check, LinearLayout.LayoutParams(dp(72), dp(72)))
        card.addView(title, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(16) })
        card.addView(name, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(4) })
        addView(card, LayoutParams(dp(260), -2, Gravity.CENTER))
        // Nothing to see for a save that is over at once; the check is then the first thing.
        card.visibility = View.INVISIBLE
    }

    fun showSaving(fileName: String) {
        card.visibility = View.VISIBLE
        check.visibility = View.GONE
        title.setText(R.string.lf_save_saving)
        name.text = fileName
    }

    fun showSaved(fileName: String, folderName: String) {
        card.visibility = View.VISIBLE
        check.visibility = View.VISIBLE
        title.text = context.getString(R.string.lf_save_saved_format, folderName)
        name.text = fileName
        card.scaleX = 0.85f
        card.scaleY = 0.85f
        card.animate().scaleX(1f).scaleY(1f).setInterpolator(OvershootInterpolator()).start()
        check.play()
        announceForAccessibility("${title.text}. $fileName")
    }

    private fun text(sizeSp: Float, colorRes: Int) = TextView(context).apply {
        textSize = sizeSp
        gravity = Gravity.CENTER
        setTextColor(ContextCompat.getColor(context, colorRes))
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    private class CheckView(context: Context) : View(context) {
        private val circle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF30D158.toInt() }
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val tick = Path()
        private val drawn = Path()
        private var progress = 0f
        // Follows the system's animation speed, and finishes at once with animations off.
        private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = DURATION_MILLIS
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidate()
            }
        }

        fun play() {
            animator.start()
        }

        override fun onDetachedFromWindow() {
            animator.cancel()
            super.onDetachedFromWindow()
        }

        override fun onDraw(canvas: Canvas) {
            val size = min(width, height).toFloat()
            // The circle grows first, then the tick is drawn across it.
            val grow = (progress / CIRCLE_PART).coerceAtMost(1f)
            canvas.drawCircle(width / 2f, height / 2f, size / 2f * grow, circle)
            val written = ((progress - CIRCLE_PART) / (1f - CIRCLE_PART)).coerceIn(0f, 1f)
            if (written == 0f) {
                return
            }
            tick.reset()
            tick.moveTo(size * 0.28f, size * 0.52f)
            tick.lineTo(size * 0.44f, size * 0.67f)
            tick.lineTo(size * 0.73f, size * 0.37f)
            drawn.reset()
            val measure = PathMeasure(tick, false)
            measure.getSegment(0f, measure.length * written, drawn, true)
            stroke.strokeWidth = size * 0.09f
            canvas.drawPath(drawn, stroke)
        }

        private companion object {
            const val DURATION_MILLIS = 450L
            const val CIRCLE_PART = 0.4f
        }
    }
}
