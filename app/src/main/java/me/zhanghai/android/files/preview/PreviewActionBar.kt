/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.preview

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import com.example.liquidglass.LiquidGlassView
import me.zhanghai.android.files.R
import me.zhanghai.android.files.adaptive.GlassStyle
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.file.isApk
import me.zhanghai.android.files.filelist.isListable
import me.zhanghai.android.files.util.getColorByAttr
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * What can be done with the previewed file, as drops of glass floating over [backdrop]: Open or
 * Install in the theme colour, and Share. The labels lie on the glass rather than inside it, so
 * the light veil that keeps the glass white does not pale them.
 */
@SuppressLint("ViewConstructor")
internal class PreviewActionBar(
    context: Context,
    private val backdrop: View,
    private val actions: Actions
) : LinearLayout(context) {
    class Actions(
        val open: (FileItem) -> Unit,
        val install: (FileItem) -> Unit,
        val viewContents: (FileItem) -> Unit,
        val share: (FileItem) -> Unit
    )

    /** The window is in front again, for example after the installer. */
    var onWindowFocused: (() -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val mainText = TextView(context)
    private val contentsPiece: View
    private var file: FileItem? = null

    /** From the end of the parent up to the top of the bar. */
    val coveredHeight: Int
        get() = dp(HEIGHT_DP + MARGIN_DP)

    init {
        orientation = HORIZONTAL
        clipChildren = false
        clipToPadding = false
        // Room for the shadows, which a fading view would cut off.
        setPadding(dp(ROOM_DP), dp(ROOM_DP), dp(ROOM_DP), dp(ROOM_DP))
        addMainPiece()
        contentsPiece = addIconPiece(
            R.drawable.directory_icon_white_24dp, R.string.lf_preview_apk_contents
        ) { actions.viewContents(it) }
        addIconPiece(R.drawable.share_icon_control_normal_24dp, R.string.share) {
            actions.share(it)
        }
    }

    fun newLayoutParams(): FrameLayout.LayoutParams =
        FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, dp(HEIGHT_DP + 2 * ROOM_DP),
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        ).apply { bottomMargin = dp(MARGIN_DP - ROOM_DP) }

    /** Keeps clear of [inset] at the end of the parent. */
    fun setBottomInset(inset: Int) {
        val params = layoutParams as FrameLayout.LayoutParams
        val margin = inset + dp(MARGIN_DP - ROOM_DP)
        if (params.bottomMargin != margin) {
            params.bottomMargin = margin
            layoutParams = params
        }
    }

    fun bind(file: FileItem) {
        this.file = file
        val isApk = file.mimeType.isApk
        mainText.setText(if (isApk) R.string.install else R.string.lf_preview_open)
        contentsPiece.isVisible = isApk && file.isListable
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)

        if (hasWindowFocus) {
            onWindowFocused?.invoke()
        }
    }

    private fun addMainPiece() {
        val primary = context.getColorByAttr(androidx.appcompat.R.attr.colorPrimary)
        val glass = newGlass()
        glass.setGlassTint(primary, 0.96f)
        // A pale theme colour (the monochrome one) needs a dark label.
        val isPale = ColorUtils.calculateLuminance(primary) > 0.5
        val color = if (isPale) Color.BLACK else Color.WHITE
        mainText.gravity = Gravity.CENTER
        mainText.maxLines = 1
        mainText.typeface = Typeface.DEFAULT_BOLD
        // The capsule has a fixed height, so the label stops growing where it would be cut off.
        val textSize =
            TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 16f, resources.displayMetrics)
        mainText.setTextSize(TypedValue.COMPLEX_UNIT_PX, min(textSize, 22 * density))
        mainText.setTextColor(color)
        mainText.setPadding(dp(32), 0, dp(32), 0)
        mainText.minWidth = dp(120)
        val alpha = if (GlassStyle.isSolid(context)) 0xFF else FILL_ALPHA
        val fill = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(
                ColorUtils.setAlphaComponent(
                    if (isPale) primary else ColorUtils.blendARGB(primary, Color.WHITE, 0.22f),
                    alpha
                ),
                ColorUtils.setAlphaComponent(
                    if (isPale) ColorUtils.blendARGB(primary, Color.BLACK, 0.14f) else primary,
                    alpha
                )
            )
        )
        fill.cornerRadius = dp(HEIGHT_DP) / 2f
        // A pale capsule lies on white pages too, so its rim is dark.
        fill.setStroke(
            line(),
            when {
                isPale -> 0x59000000
                GlassStyle.isNight(this) -> 0x59FFFFFF
                else -> 0x99FFFFFF.toInt()
            }
        )
        addPiece(
            glass, mainText, fill, ViewGroup.LayoutParams.WRAP_CONTENT,
            ColorUtils.setAlphaComponent(color, 0x33)
        ) { if (it.mimeType.isApk) actions.install(it) else actions.open(it) }
    }

    private fun addIconPiece(iconRes: Int, descriptionRes: Int, onClick: (FileItem) -> Unit): View {
        val glass = newGlass()
        val color = GlassStyle.glyphColor(this)
        val icon = ImageView(context)
        icon.setImageResource(iconRes)
        icon.scaleType = ImageView.ScaleType.CENTER
        icon.contentDescription = context.getString(descriptionRes)
        icon.setColorFilter(color)
        val sheen = if (GlassStyle.isNight(this) && !GlassStyle.isSolid(context)) {
            GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0x29FFFFFF, 0x05FFFFFF)
            ).apply {
                cornerRadius = dp(HEIGHT_DP) / 2f
                setStroke(line(), 0x4DFFFFFF)
            }
        } else {
            null
        }
        val piece = addPiece(
            glass, icon, sheen, dp(HEIGHT_DP), ColorUtils.setAlphaComponent(color, 0x33), onClick
        )
        (piece.layoutParams as LayoutParams).marginStart = dp(GAP_DP)
        return piece
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun addPiece(
        glass: LiquidGlassView,
        button: View,
        fill: Drawable?,
        width: Int,
        rippleColor: Int,
        onClick: (FileItem) -> Unit
    ): View {
        val piece = FrameLayout(context)
        piece.clipChildren = false
        val mask = GradientDrawable().apply {
            cornerRadius = dp(HEIGHT_DP) / 2f
            setColor(Color.WHITE)
        }
        button.background = RippleDrawable(ColorStateList.valueOf(rippleColor), fill, mask)
        button.isFocusable = true
        button.setOnClickListener { file?.let(onClick) }
        // Above the glass, which is lifted in light mode, without a shadow of its own.
        button.outlineProvider = null
        button.elevation = 12 * density
        button.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> swell(piece, PRESSED_SCALE)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> swell(piece, 1f)
            }
            false
        }
        val match = ViewGroup.LayoutParams.MATCH_PARENT
        piece.addView(glass, FrameLayout.LayoutParams(match, match))
        piece.addView(button, FrameLayout.LayoutParams(width, match))
        addView(piece, LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, match))
        return piece
    }

    private fun swell(piece: View, scale: Float) {
        piece.animate().scaleX(scale).scaleY(scale).setDuration(220)
            .setInterpolator(OvershootInterpolator(3f)).start()
    }

    private fun newGlass(): LiquidGlassView {
        val glass = LiquidGlassView(context)
        glass.cornerRadius = dp(HEIGHT_DP) / 2f
        GlassStyle.applyNav(glass, backdrop)
        glass.bevelWidth = 18 * density
        glass.refractionHeight = 26 * density
        glass.enablePressEffect = false
        glass.isClickable = false
        glass.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        GlassStyle.lift(glass)
        GlassStyle.applyLightBubble(glass, dp(HEIGHT_DP) / 2f)
        return glass
    }

    private fun line(): Int = density.toInt().coerceAtLeast(1)

    private fun dp(value: Int): Int = (value * density).roundToInt()

    private companion object {
        const val HEIGHT_DP = 52
        const val MARGIN_DP = 16
        const val ROOM_DP = 14
        const val GAP_DP = 10
        const val FILL_ALPHA = 0xB3
        const val PRESSED_SCALE = 1.07f
    }
}
