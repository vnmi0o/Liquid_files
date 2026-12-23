/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filetools

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import androidx.core.view.ViewCompat
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

/** A photo with the outline of a page on it, whose corners can be dragged under a magnifier. */
class CornerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {
    private val density = resources.displayMetrics.density

    var photo: Bitmap? = null
        set(value) {
            field = value
            updateFrame()
            invalidate()
        }

    /** As in [ScanMath]. */
    var corners: List<Float> = ScanMath.DEFAULT_CORNERS
        set(value) {
            field = value
            updateExclusion()
            invalidate()
        }

    private val frame = RectF()
    private val outline = Path()
    private val lens = Path()
    private val lensSource = Rect()
    private val lensTarget = RectF()

    private val photoPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val shadePaint = Paint().apply { color = 0x73000000 }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2 * density
        color = Color.WHITE
        setShadowLayer(3 * density, 0f, 0f, 0x99000000.toInt())
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        setShadowLayer(4 * density, 0f, density, 0x66000000)
    }

    private var dragged = -1
    private var grabX = 0f
    private var grabY = 0f

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)

        updateFrame()
    }

    private fun updateFrame() {
        val photo = photo ?: return
        // Room for the handles of corners at the very edge.
        val margin = MARGIN_DP * density
        val scale = min(
            (width - 2 * margin) / photo.width, (height - 2 * margin) / photo.height
        ).coerceAtLeast(0f)
        val halfWidth = photo.width * scale / 2
        val halfHeight = photo.height * scale / 2
        frame.set(
            width / 2f - halfWidth, height / 2f - halfHeight,
            width / 2f + halfWidth, height / 2f + halfHeight
        )
        updateExclusion()
    }

    private fun cornerX(index: Int): Float = frame.left + corners[2 * index] * frame.width()

    private fun cornerY(index: Int): Float = frame.top + corners[2 * index + 1] * frame.height()

    /** Dragging a corner near the edge of the screen must not go back. */
    private fun updateExclusion() {
        if (frame.isEmpty) {
            return
        }
        val reach = 24 * density
        ViewCompat.setSystemGestureExclusionRects(this, List(4) {
            Rect(
                (cornerX(it) - reach).toInt(), (cornerY(it) - reach).toInt(),
                (cornerX(it) + reach).toInt(), (cornerY(it) + reach).toInt()
            )
        })
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val photo = photo ?: return
        canvas.drawBitmap(photo, null, frame, photoPaint)
        setOutline()
        canvas.save()
        clipOut(canvas)
        canvas.drawRect(frame, shadePaint)
        canvas.restore()
        canvas.drawPath(outline, linePaint)
        for (index in 0..3) {
            val radius = (if (index == dragged) 6 else 11) * density
            canvas.drawCircle(cornerX(index), cornerY(index), radius, dotPaint)
        }
        if (dragged >= 0) {
            drawLens(canvas, photo)
        }
    }

    private fun setOutline() {
        outline.rewind()
        outline.moveTo(cornerX(0), cornerY(0))
        for (index in 1..3) {
            outline.lineTo(cornerX(index), cornerY(index))
        }
        outline.close()
    }

    private fun clipOut(canvas: Canvas) {
        @Suppress("DEPRECATION")
        canvas.clipPath(outline, android.graphics.Region.Op.DIFFERENCE)
    }

    /** What lies under the finger, at the top on the other side. */
    private fun drawLens(canvas: Canvas, photo: Bitmap) {
        val radius = min(LENS_DP * density, min(width, height) / 4f)
        val x = cornerX(dragged)
        val y = cornerY(dragged)
        val inset = radius + 12 * density
        val centerX = if (x < width / 2f) width - inset else inset
        val centerY = if (y < height / 2f && height > width) height - inset else inset
        lens.rewind()
        lens.addCircle(centerX, centerY, radius, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(lens)
        canvas.drawColor(Color.BLACK)
        val scale = frame.width() / photo.width * LENS_ZOOM
        val reach = radius / scale
        val photoX = corners[2 * dragged] * photo.width
        val photoY = corners[2 * dragged + 1] * photo.height
        lensSource.set(
            (photoX - reach).roundToInt().coerceAtLeast(0),
            (photoY - reach).roundToInt().coerceAtLeast(0),
            (photoX + reach).roundToInt().coerceAtMost(photo.width),
            (photoY + reach).roundToInt().coerceAtMost(photo.height)
        )
        lensTarget.set(
            centerX + (lensSource.left - photoX) * scale, centerY + (lensSource.top - photoY) * scale,
            centerX + (lensSource.right - photoX) * scale,
            centerY + (lensSource.bottom - photoY) * scale
        )
        canvas.drawBitmap(photo, lensSource, lensTarget, photoPaint)
        canvas.translate(centerX, centerY)
        canvas.scale(LENS_ZOOM, LENS_ZOOM)
        canvas.translate(-x, -y)
        val lineWidth = linePaint.strokeWidth
        linePaint.strokeWidth = lineWidth / LENS_ZOOM
        canvas.drawPath(outline, linePaint)
        linePaint.strokeWidth = lineWidth
        canvas.restore()
        canvas.drawCircle(centerX, centerY, radius, linePaint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (photo == null || frame.isEmpty) {
            return false
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val nearest = (0..3).minByOrNull {
                    hypot(cornerX(it) - event.x, cornerY(it) - event.y)
                }!!
                val distanceX = cornerX(nearest) - event.x
                val distanceY = cornerY(nearest) - event.y
                if (hypot(distanceX, distanceY) > REACH_DP * density) {
                    return false
                }
                dragged = nearest
                grabX = distanceX
                grabY = distanceY
                parent?.requestDisallowInterceptTouchEvent(true)
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> if (dragged >= 0) {
                val moved = corners.toMutableList()
                moved[2 * dragged] =
                    ((event.x + grabX - frame.left) / frame.width()).coerceIn(0f, 1f)
                moved[2 * dragged + 1] =
                    ((event.y + grabY - frame.top) / frame.height()).coerceIn(0f, 1f)
                if (ScanMath.isValid(moved)) {
                    corners = moved
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragged = -1
                invalidate()
            }
        }
        return true
    }

    private companion object {
        const val MARGIN_DP = 24
        const val REACH_DP = 56
        const val LENS_DP = 60
        const val LENS_ZOOM = 3f
    }
}
