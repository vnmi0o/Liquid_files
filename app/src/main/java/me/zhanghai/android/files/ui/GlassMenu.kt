/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.SystemClock
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.content.res.AppCompatResources
import androidx.appcompat.view.menu.MenuItemImpl
import androidx.appcompat.widget.PopupMenu
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnPreDraw
import com.example.liquidglass.LiquidGlassView
import me.zhanghai.android.files.R
import me.zhanghai.android.files.adaptive.DebugFlags
import me.zhanghai.android.files.adaptive.GlassStyle
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A menu of liquid glass, drawn inside the activity window so the glass refracts the screen
 * behind it like the dock does. It grows out of a bubble on the anchor into its rounded shape and
 * shrinks back into it when closed. A finger can slide across its rows, see [GlassMenuSlide].
 */
object GlassMenu {
    private var current: Session? = null

    val isOpen: Boolean
        get() = current != null

    /** Whether a menu is open in the window with the root view [root]. */
    fun isOpenIn(root: View): Boolean = current?.isIn(root) == true

    /** With [atX], a distance into a wide [anchor], the menu opens there, not at its end. */
    fun show(anchor: View, menu: Menu, atX: Int? = null, onItemClick: (MenuItem) -> Unit) {
        current?.dismiss(animate = true)
        current = null
        val items = visibleItems(menu)
        if (items.isEmpty()) {
            return
        }
        val activity = anchor.context.findActivity() as? ComponentActivity
        val content = activity?.findViewById<ViewGroup>(android.R.id.content)
        if (activity == null || content == null || !anchor.isAttachedToWindow ||
            anchor.rootView !== content.rootView) {
            showFallback(anchor, menu, items, onItemClick)
            return
        }
        val session = Session(activity, content, anchor, atX, items, onItemClick)
        current = session
        session.open()
        // Now that the menu is open, this puts the other glass to rest.
        GlassStyle.wakeAll()
    }

    /** Closes the open menu, if any. */
    fun dismiss() {
        current?.dismiss(animate = true)
        current = null
    }

    /**
     * Lets a finger that stays on [button] open its menu and slide straight onto a row. The menu
     * is opened with the button's own click listener, so set that as usual; it must call [show]
     * with [button] as the anchor. Replaces the button's touch listener. [canOpen] is asked on
     * every touch, for buttons that only sometimes open a menu.
     */
    fun enablePressAndSlide(button: View, canOpen: () -> Boolean = { true }) {
        button.setOnTouchListener(GlassMenuPress(button, canOpen))
    }

    /** Clicks [button] and returns the menu this opened on it, if any. */
    internal fun openByPress(button: View): Session? {
        val before = current
        button.performClick()
        return current?.takeIf { it !== before && it.isAnchoredTo(button) }
    }

    internal fun onSessionEnded(session: Session) {
        if (current === session) {
            current = null
        }
    }

    /** Items an action bar already shows as buttons stay out of its overflow menu. */
    @SuppressLint("RestrictedApi")
    private fun visibleItems(menu: Menu): List<MenuItem> =
        (0 until menu.size()).map { menu.getItem(it) }
            .filter { it.isVisible && (it as? MenuItemImpl)?.isActionButton != true }

    /** Outside an activity window (a dialog, say) there is no screen to refract: plain popup. */
    private fun showFallback(
        anchor: View,
        menu: Menu,
        items: List<MenuItem>,
        onItemClick: (MenuItem) -> Unit
    ) {
        val popup = PopupMenu(anchor.context, anchor)
        for (item in items) {
            if (item.hasSubMenu()) {
                val sub = popup.menu.addSubMenu(item.groupId, item.itemId, item.order, item.title)
                val subMenu = item.subMenu!!
                for (i in 0 until subMenu.size()) {
                    copyItem(sub, subMenu.getItem(i))
                }
            } else {
                copyItem(popup.menu, item)
            }
        }
        popup.setOnMenuItemClickListener { copy ->
            val original = menu.findItem(copy.itemId)
            if (original != null && !original.hasSubMenu()) {
                onItemClick(original)
            }
            true
        }
        popup.show()
    }

    private fun copyItem(target: Menu, item: MenuItem) {
        if (!item.isVisible) {
            return
        }
        target.add(item.groupId, item.itemId, item.order, item.title).apply {
            isCheckable = item.isCheckable
            isChecked = item.isChecked
            isEnabled = item.isEnabled
        }
    }

    private tailrec fun Context.findActivity(): Activity? =
        when (this) {
            is Activity -> this
            is ContextWrapper -> baseContext.findActivity()
            else -> null
        }

    internal class Session(
        private val activity: ComponentActivity,
        private val content: ViewGroup,
        private val anchor: View,
        private val atX: Int?,
        private val items: List<MenuItem>,
        private val onItemClick: (MenuItem) -> Unit
    ) {
        private val density = activity.resources.displayMetrics.density
        private val night = GlassStyle.isNight(content)
        private val glyph = GlassStyle.glyphColor(content)
        private val slow = DebugFlags.value("slow").toFloatOrNull()?.takeIf { it > 0f } ?: 1f
        private val lensPath = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

        private val overlay = object : FrameLayout(activity) {
            override fun dispatchTouchEvent(event: MotionEvent): Boolean =
                onOverlayTouch(event) || super.dispatchTouchEvent(event)

            /** Takes the gesture away from the row or scroller that has it. */
            fun cancelChildren() {
                val now = SystemClock.uptimeMillis()
                val cancel = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
                super.dispatchTouchEvent(cancel)
                cancel.recycle()
            }

            @SuppressLint("ClickableViewAccessibility")
            override fun onTouchEvent(event: MotionEvent): Boolean {
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    dismiss(animate = true)
                }
                return true
            }
        }
        private val card = ShapeFrame(activity)
        private val glass = LiquidGlassView(activity)
        private val list = LinearLayout(activity)
        private val scroll = ScrollView(activity)
        private val rows = mutableListOf<View>()
        private val slide = GlassMenuSlide(
            scroll, list, rows, glyph, night, { areRowsReadable() }, { applyCardTransform() }
        )
        private val shapeRect = RectF()

        private var cardWidth = 0
        private var cardHeight = 0
        private var cardLeft = 0
        private var cardTop = 0
        private var finalRadius = 0f
        private var circle = 0f
        private var circleX = 0f
        private var circleY = 0f
        private var offsetX = 0f
        private var offsetY = 0f
        private var progress = 0f
        private var rim = 0f

        // The card's own motion; the slide's stretch is added on top of it.
        private var baseScale = 1f
        private var baseX = 0f
        private var baseY = 0f

        private val touchSlop = ViewConfiguration.get(activity).scaledTouchSlop
        private var pointerId = MotionEvent.INVALID_POINTER_ID
        private var downX = 0f
        private var downY = 0f
        private var pressed = false
        private var sliding = false
        private var forwarding = false
        private val hold = Runnable { onHold() }

        private var animator: ValueAnimator? = null
        private var backAnimator: ValueAnimator? = null
        private var closing = false
        private var ended = false
        private var observer: ViewTreeObserver? = null

        private val backCallback = object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                dismiss(animate = true)
            }

            override fun handleOnBackProgressed(backEvent: BackEventCompat) {
                if (!closing && animator == null) {
                    backAnimator?.cancel()
                    baseScale = 1f - 0.06f * backEvent.progress
                    applyCardTransform()
                }
            }

            override fun handleOnBackCancelled() {
                backAnimator?.cancel()
                backAnimator = ValueAnimator.ofFloat(baseScale, 1f).apply {
                    duration = 120
                    addUpdateListener {
                        baseScale = it.animatedValue as Float
                        applyCardTransform()
                    }
                    start()
                }
            }
        }

        private val preDraw = ViewTreeObserver.OnPreDrawListener {
            if (!anchor.isShown) {
                dismiss(animate = false)
            }
            true
        }

        private val attachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}

            override fun onViewDetachedFromWindow(v: View) {
                dismiss(animate = false)
            }
        }

        fun open() {
            buildList()
            if (!measureAndPlace()) {
                end()
                return
            }
            content.addView(
                overlay, ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            GlassStyle.holdLight(glass)
            activity.onBackPressedDispatcher.addCallback(backCallback)
            anchor.addOnAttachStateChangeListener(attachListener)
            observer = overlay.viewTreeObserver.also { it.addOnPreDrawListener(preDraw) }
            render(0f, 0f, 1f)
            card.alpha = 0f
            val opening = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = (OPEN_MS * slow).toLong()
                interpolator = LinearInterpolator()
                addUpdateListener {
                    val t = it.animatedValue as Float
                    card.alpha = GlassMenuMath.window(t, 0f, 0.12f)
                    render(
                        GlassMenuMath.spring(t), GlassMenuMath.window(t, 0.35f, 0.75f),
                        1f - GlassMenuMath.window(t, 0.7f, 1f)
                    )
                }
                addListener(object : AnimatorListenerAdapter() {
                    private var cancelled = false

                    override fun onAnimationCancel(animation: Animator) {
                        cancelled = true
                    }

                    override fun onAnimationEnd(animation: Animator) {
                        if (cancelled) {
                            return
                        }
                        animator = null
                        card.alpha = 1f
                        render(1f, 1f, 0f)
                        settleGlass()
                        focusFirstRow()
                    }
                })
            }
            animator = opening
            // Start the clock after the first layout, or its cost would eat the first frames.
            overlay.doOnPreDraw {
                if (animator === opening) {
                    opening.start()
                }
            }
        }

        fun dismiss(animate: Boolean) {
            if (ended) {
                return
            }
            if (closing) {
                if (!animate) {
                    animator?.cancel()
                    end()
                }
                return
            }
            closing = true
            GlassMenu.onSessionEnded(this)
            backCallback.remove()
            anchor.removeOnAttachStateChangeListener(attachListener)
            removePreDraw()
            animator?.cancel()
            animator = null
            stopSlide()
            if (!animate || !overlay.isAttachedToWindow) {
                end()
                return
            }
            val fromProgress = progress.coerceIn(0f, 1f)
            val fromItems = list.alpha
            val fromScale = baseScale
            val fromAlpha = card.alpha
            val fromRim = rim
            animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = (CLOSE_MS * slow).toLong()
                interpolator = LinearInterpolator()
                addUpdateListener {
                    val u = it.animatedValue as Float
                    baseScale = GlassMenuMath.lerp(fromScale, 1f, u)
                    slide.stretchFraction = 1f - u
                    card.alpha = fromAlpha * (1f - GlassMenuMath.window(u, 0.7f, 1f))
                    render(
                        fromProgress * (1f - GlassMenuMath.accelerate(u)),
                        fromItems * (1f - GlassMenuMath.window(u, 0f, 0.4f)),
                        max(fromRim, GlassMenuMath.window(u, 0f, 0.3f))
                    )
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        // Unqualified, end() would be the animator's own and recurse.
                        this@Session.end()
                    }
                })
                start()
            }
        }

        private fun end() {
            if (ended) {
                return
            }
            ended = true
            closing = true
            stopSlide()
            GlassMenu.onSessionEnded(this)
            backCallback.remove()
            anchor.removeOnAttachStateChangeListener(attachListener)
            removePreDraw()
            (overlay.parent as? ViewGroup)?.removeView(overlay)
        }

        private fun removePreDraw() {
            observer?.let {
                if (it.isAlive) {
                    it.removeOnPreDrawListener(preDraw)
                }
            }
            observer = null
            if (overlay.viewTreeObserver.isAlive) {
                overlay.viewTreeObserver.removeOnPreDrawListener(preDraw)
            }
        }

        private fun buildList() {
            list.orientation = LinearLayout.VERTICAL
            // The rows never overlap, so fading them needs no layer.
            list.forceHasOverlappingRendering(false)
            val padding = dp(6)
            list.setPadding(0, padding, 0, padding)
            val anyCheckable = items.any { it.isCheckable }
            var lastGroup: Int? = null
            for (item in items) {
                if (lastGroup != null && item.groupId != lastGroup) {
                    list.addView(divider())
                }
                lastGroup = item.groupId
                val row = row(item, anyCheckable)
                list.addView(row)
                rows += row
            }
            scroll.isVerticalScrollBarEnabled = false
            scroll.isVerticalFadingEdgeEnabled = false
            scroll.overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            scroll.addView(
                slide.content, ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        @SuppressLint("RestrictedApi")
        private fun row(item: MenuItem, anyCheckable: Boolean): View {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(48)
                setPaddingRelative(dp(if (anyCheckable) 12 else 20), dp(4), dp(20), dp(4))
                background = rowBackground()
                isEnabled = item.isEnabled
                isClickable = true
                isFocusable = true
                alpha = if (item.isEnabled) 1f else 0.38f
            }
            if (anyCheckable) {
                row.addView(
                    ImageView(activity).apply {
                        setImageDrawable(
                            AppCompatResources.getDrawable(
                                activity, R.drawable.check_icon_control_normal_24dp
                            )
                        )
                        imageTintList = ColorStateList.valueOf(glyph)
                        visibility = if (item.isChecked) View.VISIBLE else View.INVISIBLE
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    },
                    LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(10) }
                )
            }
            row.addView(
                TextView(activity).apply {
                    text = item.title
                    setTextColor(glyph)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                    maxLines = 3
                    ellipsize = TextUtils.TruncateAt.END
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            val trailing = when {
                item.hasSubMenu() ->
                    AppCompatResources.getDrawable(activity, R.drawable.arrow_end_icon_white_24dp)
                else -> item.icon
            }
            if (trailing != null) {
                row.addView(
                    ImageView(activity).apply {
                        setImageDrawable(trailing.mutate())
                        imageTintList = ColorStateList.valueOf(glyph)
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    },
                    LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginStart = dp(16) }
                )
            }
            if (item.isCheckable) {
                val exclusive = (item as? MenuItemImpl)?.isExclusiveCheckable == true
                row.setAccessibilityDelegate(object : View.AccessibilityDelegate() {
                    override fun onInitializeAccessibilityNodeInfo(
                        host: View,
                        info: AccessibilityNodeInfo
                    ) {
                        super.onInitializeAccessibilityNodeInfo(host, info)
                        info.className = if (exclusive) {
                            "android.widget.RadioButton"
                        } else {
                            "android.widget.CheckBox"
                        }
                        info.isCheckable = true
                        info.isChecked = item.isChecked
                    }
                })
            }
            row.setOnClickListener { onRowClick(item) }
            return row
        }

        private fun onRowClick(item: MenuItem) {
            if (closing || !item.isEnabled) {
                return
            }
            val subMenu = item.subMenu
            if (item.hasSubMenu() && subMenu != null) {
                // Never dispatch a submenu item: appcompat would open its own popup for it.
                GlassMenu.show(anchor, subMenu, atX, onItemClick)
                return
            }
            dismiss(animate = true)
            onItemClick(item)
        }

        private fun rowBackground(): RippleDrawable {
            val mask = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(Color.WHITE)
            }
            val ripple = ColorUtils.setAlphaComponent(glyph, if (night) 0x33 else 0x1F)
            return RippleDrawable(
                ColorStateList.valueOf(ripple), null, InsetDrawable(mask, dp(6), 0, dp(6), 0)
            )
        }

        private fun divider(): View =
            View(activity).apply {
                setBackgroundColor(ColorUtils.setAlphaComponent(glyph, 0x24))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, max(1, (density * 0.75f).roundToInt())
                ).apply {
                    topMargin = dp(4)
                    bottomMargin = dp(4)
                }
            }

        /** Measures the rows, then sizes and places the card once, at its final size. */
        private fun measureAndPlace(): Boolean {
            val contentLocation = IntArray(2).also { content.getLocationInWindow(it) }
            val anchorLocation = IntArray(2).also { anchor.getLocationInWindow(it) }
            val insets = ViewCompat.getRootWindowInsets(content)?.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val root = content.rootView
            val margin = dp(EDGE_MARGIN_DP)
            val bounds = GlassMenuMath.Rect(
                max((insets?.left ?: 0) + margin - contentLocation[0], margin),
                max((insets?.top ?: 0) + margin - contentLocation[1], margin),
                min(root.width - (insets?.right ?: 0) - margin - contentLocation[0],
                    content.width - margin),
                min(root.height - (insets?.bottom ?: 0) - margin - contentLocation[1],
                    content.height - margin)
            )
            if (bounds.width <= 0 || bounds.height <= 0) {
                return false
            }
            val maxWidth = min(bounds.width, dp(MAX_WIDTH_DP))
            list.measure(
                View.MeasureSpec.makeMeasureSpec(maxWidth, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            val width = list.measuredWidth.coerceIn(min(dp(MIN_WIDTH_DP), maxWidth), maxWidth)
            list.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            var left = anchorLocation[0] - contentLocation[0]
            var right = left + anchor.width
            if (atX != null) {
                val half = min(dp(24), anchor.width / 2)
                left += atX.coerceIn(half, anchor.width - half) - half
                right = left + 2 * half
            }
            val anchorRect = GlassMenuMath.Rect(
                left, anchorLocation[1] - contentLocation[1],
                right, anchorLocation[1] - contentLocation[1] + anchor.height
            )
            val placement =
                GlassMenuMath.place(anchorRect, width, list.measuredHeight, bounds, dp(GAP_DP))
            val rect = placement.rect
            if (rect.width <= 0 || rect.height <= 0) {
                return false
            }
            cardWidth = rect.width
            cardHeight = rect.height
            cardLeft = rect.left
            cardTop = rect.top
            finalRadius = min(dp(CORNER_DP).toFloat(), cardHeight / 2f)
            circle = min(anchor.width, anchor.height).toFloat()
                .coerceIn(dp(32).toFloat(), dp(56).toFloat())
                .coerceAtMost(min(cardWidth, cardHeight).toFloat())
            val anchorCenterX = (anchorRect.left + anchorRect.right) / 2f
            val anchorCenterY = (anchorRect.top + anchorRect.bottom) / 2f
            circleX = (anchorCenterX - rect.left).coerceIn(circle / 2, cardWidth - circle / 2)
            circleY = (anchorCenterY - rect.top).coerceIn(circle / 2, cardHeight - circle / 2)
            offsetX = anchorCenterX - (rect.left + circleX)
            offsetY = anchorCenterY - (rect.top + circleY)

            glass.apply {
                GlassStyle.applyNav(this, content, live = false)
                // The screen behind an open menu does not move; draw the glass only when asked.
                enableDynamicBackground = false
                if (night) {
                    setGlassTint(0xFF2C2C2E.toInt(), 0.9f)
                } else {
                    setGlassTint(Color.WHITE, 0.9f)
                }
                enablePressEffect = false
                cornerRadius = finalRadius
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            card.addView(
                glass, FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            // The glass alone let large text behind read straight through the rows.
            if (GlassStyle.isEnabled) {
                card.addView(
                    View(activity).apply {
                        setBackgroundColor(if (night) 0xC01E1E21.toInt() else 0xC0FFFFFF.toInt())
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    },
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
            }
            card.addView(
                scroll, FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            card.isClickable = true
            card.elevation = dp(if (night) 6 else 10).toFloat()
            card.pivotX = circleX
            card.pivotY = circleY
            card.rimColor = if (night) 0x40FFFFFF else 0x99FFFFFF.toInt()
            overlay.addView(
                card, FrameLayout.LayoutParams(cardWidth, cardHeight).apply {
                    gravity = Gravity.LEFT or Gravity.TOP
                    leftMargin = rect.left
                    topMargin = rect.top
                }
            )
            return true
        }

        /**
         * One frame: [shape] is the bubble-to-card progress (past 1 while the spring overshoots),
         * [itemsAlpha] fades the rows, [rimAlpha] the rim drawn along the moving edge.
         */
        private fun render(shape: Float, itemsAlpha: Float, rimAlpha: Float) {
            progress = shape
            rim = rimAlpha
            val p = shape.coerceIn(0f, 1f)
            val over = (shape - 1f).coerceAtLeast(0f)
            val half = circle / 2
            shapeRect.set(
                GlassMenuMath.lerp(circleX - half, 0f, p),
                GlassMenuMath.lerp(circleY - half, 0f, p),
                GlassMenuMath.lerp(circleX + half, cardWidth.toFloat(), p),
                GlassMenuMath.lerp(circleY + half, cardHeight.toFloat(), p)
            )
            val radius = GlassMenuMath.lerp(half, finalRadius, p)
                .coerceAtMost(min(shapeRect.width(), shapeRect.height()) / 2)
            card.setShape(shapeRect, radius, rimAlpha)
            if (!closing) {
                baseScale = 1f + over * OVERSHOOT_SCALE
            }
            baseX = offsetX * (1f - p)
            baseY = offsetY * (1f - p)
            applyCardTransform()
            list.alpha = itemsAlpha
            slide.onRowsAlpha(itemsAlpha)
            if (lensPath) {
                // Below API 33 the glass renders on the CPU, so it is only clipped, not reshaped.
                val small = min(shapeRect.width(), shapeRect.height())
                glass.bevelWidth = min(BEVEL_DP * density, small * 0.3f).coerceAtLeast(2f)
                glass.refractionHeight = GlassMenuMath.lerp(10f, REFRACTION_DP, p) * density
                if (p >= 1f) {
                    glass.setPrimaryShape(null, 0f)
                } else {
                    glass.setPrimaryShape(shapeRect, radius)
                }
            }
        }

        /** Only view properties change here, so the glass is moved and stretched, not redrawn. */
        private fun applyCardTransform() {
            val width = cardWidth.toFloat()
            val height = cardHeight.toFloat()
            val pullX = slide.stretchX
            val pullY = slide.stretchY
            val longerX = GlassMenuMath.stretchScale(pullX, width)
            val longerY = GlassMenuMath.stretchScale(pullY, height)
            // Pulled one way, the card gets a little narrower the other way.
            val squeezeX = 1f - (longerY - 1f) * SQUEEZE
            val squeezeY = 1f - (longerX - 1f) * SQUEEZE
            card.scaleX = baseScale * longerX * squeezeX
            card.scaleY = baseScale * longerY * squeezeY
            card.translationX = baseX +
                GlassMenuMath.stretchTranslation(pullX, width, circleX, longerX) +
                (width / 2 - circleX) * (1f - squeezeX)
            card.translationY = baseY +
                GlassMenuMath.stretchTranslation(pullY, height, circleY, longerY) +
                (height / 2 - circleY) * (1f - squeezeY)
        }

        private fun areRowsReadable(): Boolean = !closing && list.alpha >= 0.5f

        fun isAnchoredTo(view: View): Boolean = anchor === view

        fun isIn(root: View): Boolean = content.rootView === root

        /** The finger is still on the anchor, which passes its touches on in screen pixels. */
        fun beginForwarded(startX: Float, startY: Float, rawX: Float, rawY: Float) {
            if (closing) {
                return
            }
            forwarding = true
            val location = IntArray(2).also { content.getLocationOnScreen(it) }
            slide.beginFrom(startX - location[0] - cardLeft, startY - location[1] - cardTop)
            moveForwarded(rawX, rawY)
        }

        fun moveForwarded(rawX: Float, rawY: Float) {
            if (closing || !forwarding) {
                return
            }
            val location = IntArray(2).also { content.getLocationOnScreen(it) }
            slide.moveTo(rawX - location[0] - cardLeft, rawY - location[1] - cardTop)
        }

        fun endForwarded(released: Boolean) {
            if (forwarding) {
                forwarding = false
                if (!closing) {
                    slide.end(released)
                }
            }
        }

        /**
         * Watches a gesture that starts on the open menu and takes it over once it is a slide: as
         * soon as the finger moves, or, where that has to scroll a long menu, after a short hold.
         * Until then the rows and the scroller handle it as always.
         */
        private fun onOverlayTouch(event: MotionEvent): Boolean {
            if (closing) {
                return false
            }
            if (forwarding) {
                return true
            }
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    releasePress()
                    sliding = false
                    pointerId = event.getPointerId(0)
                    downX = event.x
                    downY = event.y
                    pressed = downX >= cardLeft && downX < cardLeft + cardWidth &&
                        downY >= cardTop && downY < cardTop + cardHeight &&
                        !GlassMenuPress.isExploringByTouch(activity)
                    if (pressed) {
                        overlay.postDelayed(hold, GlassMenuPress.HOLD_MS)
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    val index = event.findPointerIndex(pointerId)
                    if (index >= 0) {
                        val x = event.getX(index)
                        val y = event.getY(index)
                        if (sliding) {
                            slide.moveTo(x - cardLeft, y - cardTop)
                        } else if (pressed && hypot(x - downX, y - downY) > touchSlop) {
                            if (slide.canScroll) {
                                releasePress()
                            } else {
                                beginSlide(x, y)
                            }
                        }
                    }
                }
                MotionEvent.ACTION_POINTER_DOWN -> releasePress()
                MotionEvent.ACTION_POINTER_UP ->
                    if (sliding && event.getPointerId(event.actionIndex) == pointerId) {
                        slide.end(true)
                    }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    releasePress()
                    if (sliding) {
                        slide.end(event.actionMasked == MotionEvent.ACTION_UP)
                    }
                }
            }
            // A slide keeps the rest of its gesture; the next one starts with a new ACTION_DOWN.
            return sliding
        }

        private fun onHold() {
            if (pressed && !closing) {
                beginSlide(downX, downY)
            }
        }

        private fun beginSlide(x: Float, y: Float) {
            releasePress()
            overlay.cancelChildren()
            sliding = true
            slide.begin(x - cardLeft, y - cardTop)
        }

        private fun releasePress() {
            pressed = false
            overlay.removeCallbacks(hold)
        }

        private fun stopSlide() {
            backAnimator?.cancel()
            releasePress()
            slide.stop()
        }

        /** The card moved while it grew; sample the screen once more where it came to rest. */
        private fun settleGlass() {
            glass.setPrimaryShape(null, 0f)
            glass.bevelWidth = BEVEL_DP * density
            glass.refractionHeight = REFRACTION_DP * density
            glass.invalidate()
        }

        private fun focusFirstRow() {
            val accessibility = activity.getSystemService(
                android.view.accessibility.AccessibilityManager::class.java
            )
            if (accessibility?.isTouchExplorationEnabled != true) {
                return
            }
            val first = (0 until list.childCount).map { list.getChildAt(it) }
                .firstOrNull { it.isClickable && it.isEnabled }
            first?.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
        }

        private fun dp(value: Int): Int = (value * density).roundToInt()
    }

    /** Clips its children to an animatable rounded shape and draws a rim along it. */
    private class ShapeFrame(context: Context) : FrameLayout(context) {
        private val shape = RectF()
        private var radius = 0f
        private var rimAlpha = 0f
        private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = context.resources.displayMetrics.density
        }
        private val rimRect = RectF()

        var rimColor: Int = Color.WHITE

        init {
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(
                        shape.left.roundToInt(), shape.top.roundToInt(), shape.right.roundToInt(),
                        shape.bottom.roundToInt(), radius
                    )
                }
            }
            clipToOutline = true
        }

        fun setShape(rect: RectF, radius: Float, rimAlpha: Float) {
            shape.set(rect)
            this.radius = radius
            this.rimAlpha = rimAlpha
            invalidateOutline()
            invalidate()
        }

        override fun dispatchDraw(canvas: Canvas) {
            super.dispatchDraw(canvas)
            if (rimAlpha <= 0f) {
                return
            }
            val inset = rimPaint.strokeWidth / 2
            rimRect.set(shape.left + inset, shape.top + inset, shape.right - inset, shape.bottom - inset)
            rimPaint.color = rimColor
            rimPaint.alpha = (Color.alpha(rimColor) * rimAlpha).roundToInt()
            val r = (radius - inset).coerceAtLeast(0f)
            canvas.drawRoundRect(rimRect, r, r, rimPaint)
        }
    }

    private const val OPEN_MS = 340L
    private const val CLOSE_MS = 180L
    private const val EDGE_MARGIN_DP = 16
    private const val GAP_DP = 8
    private const val MIN_WIDTH_DP = 200
    private const val MAX_WIDTH_DP = 250
    private const val CORNER_DP = 28
    private const val BEVEL_DP = 22f
    private const val REFRACTION_DP = 30f
    private const val OVERSHOOT_SCALE = 0.6f
    private const val SQUEEZE = 0.3f
}
