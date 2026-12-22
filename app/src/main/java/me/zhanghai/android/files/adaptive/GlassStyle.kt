/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.animation.ValueAnimator
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import com.example.liquidglass.GlassAccessibilityMode
import com.example.liquidglass.LiquidGlassTabBar
import com.example.liquidglass.LiquidGlassView
import me.zhanghai.android.files.R
import me.zhanghai.android.files.settings.BooleanSettingLiveData
import me.zhanghai.android.files.settings.SettingLiveData
import me.zhanghai.android.files.util.valueCompat
import java.util.Collections
import java.util.WeakHashMap

/** One place for how the navigation glass looks: dark, with a deep lens and a spectral fringe. */
object GlassStyle {
    // Declared here rather than in Settings.kt so upstream edits to that file never touch it.
    val setting: SettingLiveData<Boolean> =
        BooleanSettingLiveData(R.string.pref_key_liquid_glass, R.bool.pref_default_value_liquid_glass)

    /** Off: every glass surface is a plain solid one that never samples or blurs the screen. */
    val isEnabled: Boolean
        get() = setting.valueCompat && !DebugFlags.on("noglass")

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
        if (!isEnabled || isNight(view)) {
            return
        }
        // Over a bright page the library's adaptive tint is a grey film.
        view.enableAdaptiveTint = false
        // [lift] already gives it a softer shadow.
        view.enableShadow = false
        val line = view.resources.displayMetrics.density.toInt().coerceAtLeast(1)
        val veil = GradientDrawable().apply {
            cornerRadius = radius
            setColor(0x80FFFFFF.toInt())
            setStroke(2 * line, 0xB3FFFFFF.toInt())
        }
        val hairline = GradientDrawable().apply {
            cornerRadius = radius
            setStroke(line, 0x1F000000)
        }
        view.foreground = LayerDrawable(arrayOf(veil, hairline))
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
        if (!isEnabled) {
            applySolid(view)
            return
        }
        val density = view.resources.displayMetrics.density
        view.backdropSource = backdrop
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

    private val liveViews = Collections.newSetFromMap(WeakHashMap<LiquidGlassView, Boolean>())

    /** Call on touches: transform-only animations raise neither a layout nor a scroll. */
    fun wakeAll() {
        for (view in liveViews) {
            if (view.isAttachedToWindow) {
                wake(view)
            }
        }
    }

    private fun wake(view: LiquidGlassView) {
        if (!isEnabled) {
            return
        }
        val rest = view.getTag(R.id.lf_glass_rest) as? Runnable ?: return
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
        val rest = Runnable { view.enableDynamicBackground = false }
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
        if (night) view.glassTint = 0 else view.setGlassTint(0xFFFFFFFF.toInt(), 0.9f)
    }

    /** A capsule that matches [applySolid], for views that are not glass views. */
    fun solidCapsule(view: View): GradientDrawable {
        val night = isNight(view)
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = view.resources.getDimension(R.dimen.pill_height) / 2
            setColor(if (night) 0xFF2A2A2E.toInt() else 0xFFF8F8FA.toInt())
            setStroke(
                view.resources.displayMetrics.density.toInt().coerceAtLeast(1),
                if (night) 0x40FFFFFF else 0x33000000
            )
        }
    }

    /**
     * The tab bar draws its moving lens with a private child view. Make that lens refract harder
     * and overflow the bar a little, like a bead of glass sitting on top of it. Best effort: if
     * the library changes, the bar simply keeps its default lens and this returns null.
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

    private const val REST_DELAY_MILLIS = 600L
    private const val REST_REFRACTION_DP = 2f
    private const val ACTIVE_REFRACTION_DP = 36f
    private const val ACTIVE_DISPERSION = 0.25f
}
