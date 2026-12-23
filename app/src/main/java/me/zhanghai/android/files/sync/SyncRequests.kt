/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.sync

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.Drawable
import androidx.lifecycle.MutableLiveData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException

/** How many devices and folders wait to be accepted, for the mark on the Sync tab. */
object SyncRequests {
    val count = MutableLiveData(0)

    /** Only a change is passed on, as observers redraw for each. */
    fun update(value: Int) {
        if (count.value != value) {
            count.value = value
        }
    }

    suspend fun check(context: Context) {
        val store = SyncStore(context)
        val config = withContext(Dispatchers.IO) { store.load() } ?: return
        val pending = try {
            withContext(Dispatchers.IO) { SyncClient(config).pendingCount() }
        } catch (e: SyncException) {
            // Not running; what was last seen still stands.
            return
        } catch (e: JSONException) {
            return
        }
        // Unless it was disconnected in the meantime.
        if (withContext(Dispatchers.IO) { store.load() } != null) {
            update(pending)
        }
    }
}

/** An icon with a red dot. Tints reach the icon only, so the dot keeps its colour. */
class SyncBadgeDrawable(private val icon: Drawable) : Drawable(), Drawable.Callback {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = DOT_COLOR }

    var isMarked = false
        set(value) {
            if (field != value) {
                field = value
                invalidateSelf()
            }
        }

    init {
        icon.callback = this
    }

    override fun draw(canvas: Canvas) {
        icon.draw(canvas)
        if (isMarked) {
            val radius = bounds.width() * DOT_RADIUS
            canvas.drawCircle(bounds.right - radius, bounds.top + radius, radius, paint)
        }
    }

    override fun onBoundsChange(bounds: Rect) {
        icon.bounds = bounds
    }

    override fun getIntrinsicWidth(): Int = icon.intrinsicWidth

    override fun getIntrinsicHeight(): Int = icon.intrinsicHeight

    override fun setAlpha(alpha: Int) {
        icon.alpha = alpha
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        icon.colorFilter = colorFilter
    }

    override fun setTintList(tint: ColorStateList?) {
        icon.setTintList(tint)
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT

    override fun isStateful(): Boolean = icon.isStateful

    override fun onStateChange(state: IntArray): Boolean = icon.setState(state)

    override fun invalidateDrawable(who: Drawable) {
        invalidateSelf()
    }

    override fun scheduleDrawable(who: Drawable, what: Runnable, `when`: Long) {
        scheduleSelf(what, `when`)
    }

    override fun unscheduleDrawable(who: Drawable, what: Runnable) {
        unscheduleSelf(what)
    }

    private companion object {
        const val DOT_COLOR = 0xFFFF3B30.toInt()
        const val DOT_RADIUS = 0.17f
    }
}
