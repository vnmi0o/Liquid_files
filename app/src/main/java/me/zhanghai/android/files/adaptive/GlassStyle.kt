/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.color.MaterialColors
import com.example.liquidglass.GlassAccessibility
import com.example.liquidglass.GlassAccessibilityMode
import com.example.liquidglass.LiquidGlassTabBar
import com.example.liquidglass.LiquidGlassView
import me.zhanghai.android.files.R
import me.zhanghai.android.files.settings.BooleanSettingLiveData
import me.zhanghai.android.files.settings.SettingLiveData
import me.zhanghai.android.files.ui.GlassMenu
import me.zhanghai.android.files.util.getColorByAttr
import me.zhanghai.android.files.util.valueCompat
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.max
import kotlin.math.min

/** One place for how the navigation glass looks: dark, with a deep lens and a spectral fringe. */
object GlassStyle {
    /** Light mode: the outlines of glass and of solid surfaces. */
    const val GLASS_HAIRLINE = 0x1F000000
    const val SOLID_HAIRLINE = 0x33000000

    // Declared here rather than in Settings.kt so upstream edits to that file never touch it.
    val setting: SettingLiveData<Boolean> =
        BooleanSettingLiveData(R.string.pref_key_liquid_glass, R.bool.pref_default_value_liquid_glass)

    /**
     * Off: every glass surface is a plain solid one that never samples or blurs the screen. Only
     * the material changes; the views, gestures and motion are the same either way.
     */
    val isEnabled: Boolean
        get() = setting.valueCompat && !DebugFlags.on("noglass")

    /** Also solid when the system asks for less transparency, as the library then draws opaque. */
    fun isSolid(context: Context): Boolean =
        !isEnabled || GlassAccessibility.prefersReducedTransparency(context)

    /** The fill of a solid surface: the usual neutral, tinted with the theme colour. */
    fun solidColor(view: View): Int =
        ColorUtils.blendARGB(
            neutralColor(view), themeColor(view), if (isNight(view)) 0.14f else 0.08f
        )

    private fun neutralColor(view: View): Int =
        if (isNight(view)) 0xFF2A2A2E.toInt() else 0xFFF8F8FA.toInt()

    private fun themeColor(view: View): Int =
        view.context.getColorByAttr(androidx.appcompat.R.attr.colorPrimary)

    fun isNight(view: View): Boolean =
        (view.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES

    /** Light mode: a soft shadow separates the white glass from the white page. */
    fun lift(view: View) {
        if (isNight(view)) {
            return
        }
        val density = view.resources.displayMetrics.density
        view.elevation = 8 * density
        view.outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(v: View, outline: android.graphics.Outline) {
                outline.setRoundRect(0, 0, v.width, v.height, v.height / 2f)
            }
        }
        view.clipToOutline = false
    }

    /**
     * Light mode, for toolbar buttons: stays white under dark icons whatever scrolls beneath, with
     * a bright rim inside a hairline so that it also shows on a white page.
     */
    fun applyLightBubble(view: LiquidGlassView, radius: Float) {
        if (isSolid(view.context) || isNight(view)) {
            return
        }
        // Over a bright page the library's adaptive tint is a grey film.
        view.enableAdaptiveTint = false
        // [lift] already gives it a softer shadow.
        view.enableShadow = false
        val line = view.resources.displayMetrics.density.toInt().coerceAtLeast(1)
        val rim = GradientDrawable().apply {
            cornerRadius = radius
            setStroke(2 * line, 0xB3FFFFFF.toInt())
        }
        val hairline = GradientDrawable().apply {
            cornerRadius = radius
            setStroke(line, GLASS_HAIRLINE)
        }
        view.foreground = LayerDrawable(arrayOf(rim, hairline))
        // A child below the content: as part of the foreground it greyed out the glyphs.
        val veil = Veil(view.context).apply {
            background = GradientDrawable().apply {
                cornerRadius = radius
                setColor(0x80FFFFFF.toInt())
            }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        view.addView(veil, 0, FrameLayout.LayoutParams(-1, -1))
    }

    /** Paints every label and icon inside the glass with [color]; the library re-colours on selection. */
    fun recolorGlyphs(root: View, color: Int) {
        when (root) {
            is android.widget.TextView -> root.setTextColor(color)
            is android.widget.ImageView -> root.setColorFilter(color)
            is android.view.ViewGroup -> for (i in 0 until root.childCount) {
                recolorGlyphs(root.getChildAt(i), color)
            }
        }
    }

    /** The colour for icons and labels that sit on the navigation glass. */
    fun glyphColor(view: View): Int = if (isNight(view)) 0xFFFFFFFF.toInt() else 0xFF1C1C1E.toInt()

    /**
     * Glass drawn with a dynamic background redraws itself on every frame, even on an idle screen.
     * With [live] it only does so during activity and shortly after.
     */
    fun applyNav(view: LiquidGlassView, backdrop: View, live: Boolean = true) {
        if (isSolid(view.context)) {
            applySolid(view)
            outline(view, SOLID_HAIRLINE)
            return
        }
        outline(view, GLASS_HAIRLINE)
        val density = view.resources.displayMetrics.density
        view.backdropSource = backdrop
        narrowBackdropToList(view, backdrop)
        view.enableDynamicBackground = false
        if (live && !DebugFlags.on("staticglass")) {
            keepLiveWhileActive(view)
        }
        view.adaptiveLensScale = false
        view.bevelWidth = 22 * density
        view.refractionHeight = 30 * density
        view.refractionFalloff = 2f
        view.dispersionStrength = 0f
        view.enableSensorHighlight = true
        if (isNight(view)) {
            view.glassTint = 0x73000000
        } else {
            // Light glass in light mode, so the dock and capsule do not sit as dark slabs.
            view.setGlassTint(0xFFFFFFFF.toInt(), 0.9f)
        }
        view.downsampleScale = 6
        view.enableOptimizedCapture = true
        view.collectFrameStats = false
    }

    /**
     * Each glass view re-records its whole backdrop on every frame, every cell of a file list
     * included, which drops frames. Capturing the list itself records only the cells under the
     * glass and looks the same, so do that whenever nothing but the list is behind the glass.
     */
    private fun narrowBackdropToList(view: LiquidGlassView, backdrop: View) {
        var list: RecyclerView? = null
        val choose = ViewTreeObserver.OnPreDrawListener {
            val current = list?.takeIf { isOnlyListBehind(view, it) }
                ?: findListBehind(view, backdrop)?.also { list = it }
            val source = current ?: backdrop
            if (current != null && current.background == null) {
                current.background = ColorDrawable(pageColor(current))
            }
            if (view.backdropSource !== source && !isSolid(view.context)) {
                view.backdropSource = source
                view.invalidate()
            }
            true
        }
        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                v.viewTreeObserver.addOnPreDrawListener(choose)
            }

            override fun onViewDetachedFromWindow(v: View) {
                v.viewTreeObserver.removeOnPreDrawListener(choose)
                list = null
            }
        })
        if (view.isAttachedToWindow) {
            view.viewTreeObserver.addOnPreDrawListener(choose)
        }
    }

    /** Only the lower half of the window: the top has the edge blur and headers over the list. */
    private fun isOnlyListBehind(view: View, list: RecyclerView): Boolean {
        if (!list.isShown || !list.isAttachedToWindow || view.width == 0) {
            return false
        }
        val glass = IntArray(2).also { view.getLocationInWindow(it) }
        val rows = IntArray(2).also { list.getLocationInWindow(it) }
        return glass[1] > view.rootView.height / 2 &&
            glass[0] >= rows[0] && glass[0] + view.width <= rows[0] + list.width &&
            glass[1] >= rows[1] && glass[1] + view.height <= rows[1] + list.height
    }

    private fun findListBehind(view: View, root: View): RecyclerView? {
        if (root === view) {
            return null
        }
        if (root is RecyclerView) {
            return root.takeIf { isOnlyListBehind(view, it) }
        }
        if (root !is ViewGroup || !root.isShown) {
            return null
        }
        for (i in 0 until root.childCount) {
            findListBehind(view, root.getChildAt(i))?.let { return it }
        }
        return null
    }

    private fun pageColor(list: View): Int {
        var view: View? = list.parent as? View
        while (view != null) {
            val color = (view.background as? ColorDrawable)?.color
            if (color != null && Color.alpha(color) == 0xFF) {
                return color
            }
            view = view.parent as? View
        }
        return MaterialColors.getColor(list, com.google.android.material.R.attr.colorSurface)
    }

    /** Light mode only; a white surface on a white page needs an edge. */
    private fun outline(view: LiquidGlassView, color: Int) {
        if (!isNight(view)) {
            view.foreground = Hairline(view, color)
        }
    }

    private val liveViews = Collections.newSetFromMap(WeakHashMap<LiquidGlassView, Boolean>())

    /** Call on touches: transform-only animations raise neither a layout nor a scroll. */
    fun wakeAll() {
        for (view in liveViews) {
            if (view.isAttachedToWindow) {
                wake(view)
            }
        }
    }

    /** As [wakeAll], but leaves the glass of the windows below a dialog alone. */
    fun wakeWindowOf(view: View) {
        val root = view.rootView
        for (glass in liveViews) {
            if (glass.isAttachedToWindow && glass.rootView === root) {
                wake(glass)
            }
        }
    }

    /** For glass that never goes live, such as a menu's: its highlight stays where it is. */
    fun holdLight(view: LiquidGlassView) {
        GlassLight.hold(view)
    }

    private fun quiet(view: LiquidGlassView) {
        val rest = view.getTag(R.id.lf_glass_rest) as? Runnable ?: return
        view.enableDynamicBackground = false
        GlassLight.hold(view)
        view.removeCallbacks(rest)
        view.postDelayed(rest, REST_DELAY_MILLIS)
    }

    private fun wake(view: LiquidGlassView) {
        if (!isEnabled) {
            return
        }
        // The screen behind an open menu stands still.
        if (GlassMenu.isOpenIn(view.rootView)) {
            quiet(view)
            return
        }
        val rest = view.getTag(R.id.lf_glass_rest) as? Runnable ?: return
        GlassLight.hold(view)
        if (!view.enableDynamicBackground) {
            view.enableDynamicBackground = true
            view.invalidate()
        }
        view.removeCallbacks(rest)
        view.postDelayed(rest, REST_DELAY_MILLIS)
    }

    private fun keepLiveWhileActive(view: LiquidGlassView) {
        if (view.getTag(R.id.lf_glass_rest) != null) {
            wake(view)
            return
        }
        val rest = Runnable {
            view.enableDynamicBackground = false
            // Follows the tilt again; the setter registers for it if the library's conditions hold.
            if (view.enableSensorHighlight) {
                view.enableSensorHighlight = false
                view.enableSensorHighlight = true
            }
        }
        view.setTag(R.id.lf_glass_rest, rest)
        liveViews.add(view)
        val onLayout = ViewTreeObserver.OnGlobalLayoutListener { wake(view) }
        val onScroll = ViewTreeObserver.OnScrollChangedListener { wake(view) }
        fun observe() {
            view.viewTreeObserver.addOnGlobalLayoutListener(onLayout)
            view.viewTreeObserver.addOnScrollChangedListener(onScroll)
            wake(view)
        }
        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = observe()

            override fun onViewDetachedFromWindow(v: View) {
                v.viewTreeObserver.removeOnGlobalLayoutListener(onLayout)
                v.viewTreeObserver.removeOnScrollChangedListener(onScroll)
                v.removeCallbacks(rest)
                view.enableDynamicBackground = false
            }
        })
        if (view.isAttachedToWindow) {
            observe()
        }
    }

    /** The library's own opaque drawing: a filled shape with a hairline rim, and no backdrop. */
    private fun applySolid(view: LiquidGlassView) {
        view.accessibilityMode = GlassAccessibilityMode.FORCE_OPAQUE
        view.backdropSource = null
        view.enableDynamicBackground = false
        view.enableSensorHighlight = false
        view.enableAdaptiveTint = false
        view.enableShadow = false
        view.collectFrameStats = false
        val night = isNight(view)
        view.overLight = !night
        paintOpaque(view, solidColor(view))
    }

    /**
     * The library derives its opaque fill from fixed greys, so recolour the paint itself. Best
     * effort: if the library changes, the surface stays its neutral grey.
     */
    private fun paintOpaque(view: LiquidGlassView, color: Int) {
        try {
            val field = LiquidGlassView::class.java.getDeclaredField("opaquePaint")
            field.isAccessible = true
            (field.get(view) as? Paint)?.colorFilter =
                PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN)
            view.invalidate()
        } catch (_: ReflectiveOperationException) {
        }
    }

    /**
     * The tab bar draws its moving lens with a private child view. Make that lens refract harder
     * and overflow the bar a little, like a bead of glass sitting on top of it. A solid lens is a
     * theme-coloured highlight instead, moving the same way. Best effort: if the library changes,
     * the bar simply keeps its default lens and this returns null.
     */
    fun tuneDroplet(bar: LiquidGlassTabBar): Lens? {
        try {
            val field = LiquidGlassTabBar::class.java.getDeclaredField("droplet")
            field.isAccessible = true
            val droplet = field.get(bar) as? LiquidGlassView ?: return null
            val density = bar.resources.displayMetrics.density
            droplet.bevelWidth = 18 * density
            // At rest a deep lens over-stretched the bar's own label into a clipped second copy;
            // it only refracts hard while pressed (see Lens.setActive).
            droplet.refractionHeight = REST_REFRACTION_DP * density
            droplet.dispersionStrength = 0f
            droplet.glassTint = if (isNight(bar)) 0x1AFFFFFF else 0x1A000000
            if (isSolid(bar.context)) {
                applySolid(droplet)
                // Neutral, not the theme colour, like the sidebar's selected row.
                paintOpaque(
                    droplet, ColorUtils.blendARGB(neutralColor(bar), glyphColor(bar), 0.12f)
                )
                // Behind the icons and labels, which an opaque lens would otherwise cover.
                val params = droplet.layoutParams
                bar.removeView(droplet)
                bar.addView(droplet, 0, params)
            }
            bar.clipChildren = false
            (bar.parent as? ViewGroup)?.clipChildren = false
            if (DebugFlags.on("nodroplet")) {
                droplet.visibility = android.view.View.INVISIBLE
            }
            return Lens(droplet)
        } catch (ignored: Throwable) {
            return null
        }
    }

    /** The lens only shows its rainbow fringe while a finger is on the bar. */
    class Lens(private val droplet: LiquidGlassView) {
        private var animator: ValueAnimator? = null

        /** Hidden while the pill is still opening, so the lens never shows mid-slide. */
        fun setHidden(hidden: Boolean) {
            droplet.animate().cancel()
            if (hidden) {
                droplet.alpha = 0f
            } else {
                droplet.animate().alpha(1f).setDuration(140).start()
            }
        }

        /** Drops the droplet's cached backdrop so it re-samples the pill after it was scaled. */
        fun refresh() {
            try {
                val cache = LiquidGlassView::class.java.getDeclaredField("cachedBackdrop")
                cache.isAccessible = true
                cache.set(droplet, null)
                val hash = LiquidGlassView::class.java.getDeclaredField("lastBackdropHash")
                hash.isAccessible = true
                hash.setInt(droplet, 0)
            } catch (_: ReflectiveOperationException) {
            }
            droplet.invalidate()
            (droplet.parent as? android.view.View)?.invalidate()
        }

        /** Pressed: deep refraction and the rainbow fringe; released: a shallow, clean lens. */
        fun setActive(active: Boolean) {
            val density = droplet.resources.displayMetrics.density
            val fromRefraction = droplet.refractionHeight
            val toRefraction =
                (if (active) ACTIVE_REFRACTION_DP else REST_REFRACTION_DP) * density
            val toDispersion = if (active) ACTIVE_DISPERSION else 0f
            // Called on every touch anywhere on screen; nothing to animate when already there.
            if (animator?.isStarted != true && fromRefraction == toRefraction &&
                droplet.dispersionStrength == toDispersion) {
                return
            }
            animator?.cancel()
            animator = ValueAnimator.ofFloat(droplet.dispersionStrength, toDispersion).apply {
                duration = if (active) 120 else 260
                startDelay = if (active) 0 else 150
                addUpdateListener {
                    droplet.dispersionStrength = it.animatedValue as Float
                    droplet.refractionHeight =
                        fromRefraction + (toRefraction - fromRefraction) * it.animatedFraction
                }
                start()
            }
        }
    }

    /** Follows the glass's own corners, also when they are set later. */
    private class Hairline(private val view: LiquidGlassView, strokeColor: Int) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = view.resources.displayMetrics.density.toInt().coerceAtLeast(1).toFloat()
            color = strokeColor
        }
        private val rect = RectF()

        override fun draw(canvas: Canvas) {
            val inset = paint.strokeWidth / 2
            rect.set(bounds)
            rect.inset(inset, inset)
            val radius =
                max(0f, min(view.cornerRadius - inset, min(rect.width(), rect.height()) / 2))
            canvas.drawRoundRect(rect, radius, radius, paint)
        }

        override fun setAlpha(alpha: Int) {
            paint.alpha = alpha
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            paint.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    /** Takes no size of its own, so a glass view that wraps its content still does. */
    private class Veil(context: Context) : View(context) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            setMeasuredDimension(exactSize(widthMeasureSpec), exactSize(heightMeasureSpec))
        }

        private fun exactSize(spec: Int): Int =
            if (MeasureSpec.getMode(spec) == MeasureSpec.EXACTLY) MeasureSpec.getSize(spec) else 0
    }

    private const val REST_DELAY_MILLIS = 600L
    private const val REST_REFRACTION_DP = 2f
    private const val ACTIVE_REFRACTION_DP = 36f
    private const val ACTIVE_DISPERSION = 0.25f
}
