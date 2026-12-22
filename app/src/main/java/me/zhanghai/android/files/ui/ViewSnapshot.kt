/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Picture
import android.os.Build
import android.view.View
import androidx.annotation.RequiresApi

/**
 * A still of a view, drawn by the GPU so that glass and blur look as they do on screen. Drawing
 * into a software bitmap would leave them out.
 */
@RequiresApi(Build.VERSION_CODES.P)
object ViewSnapshot {
    /** Null when the view is not on screen or cannot be drawn. */
    fun take(view: View, backgroundColor: Int): Bitmap? {
        if (!view.isAttachedToWindow || !view.isLaidOut || !view.isHardwareAccelerated ||
            view.width <= 0 || view.height <= 0) {
            return null
        }
        return try {
            Bitmap.createBitmap(
                ViewPicture(view, backgroundColor), view.width, view.height, Bitmap.Config.HARDWARE
            )
        } catch (e: RuntimeException) {
            e.printStackTrace()
            null
        }
    }

    /**
     * For a hardware bitmap the platform hands [draw] a hardware canvas, instead of playing back
     * something recorded earlier. Compose takes its layer snapshots the same way.
     */
    private class ViewPicture(
        private val view: View,
        private val backgroundColor: Int
    ) : Picture() {
        override fun getWidth(): Int = view.width

        override fun getHeight(): Int = view.height

        override fun requiresHardwareAcceleration(): Boolean = true

        override fun beginRecording(width: Int, height: Int): Canvas = Canvas()

        override fun endRecording() {}

        override fun draw(canvas: Canvas) {
            canvas.drawColor(backgroundColor)
            view.draw(canvas)
        }
    }
}
