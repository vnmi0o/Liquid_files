/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.folderstyle

import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.appcompat.widget.TooltipCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java8.nio.file.Path
import kotlinx.parcelize.Parcelize
import me.zhanghai.android.files.R
import me.zhanghai.android.files.compat.getDrawableCompat
import me.zhanghai.android.files.util.ParcelableArgs
import me.zhanghai.android.files.util.args
import me.zhanghai.android.files.util.dpToDimensionPixelSize
import me.zhanghai.android.files.util.putArgs
import me.zhanghai.android.files.util.show

/**
 * Picks the colour and the icon of one or several folders. Every choice applies at once, and only
 * changes what was chosen, so that several folders keep the rest of their differences.
 */
class FolderColorDialogFragment : AppCompatDialogFragment() {
    private val args by args<Args>()

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val builder = MaterialAlertDialogBuilder(requireContext(), theme)
        val dialog = builder
            .setTitle(R.string.lf_folder_color)
            .setView(createContent(builder.context))
            .setPositiveButton(android.R.string.ok, null)
            .create()
        @Suppress("DEPRECATION")
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        return dialog
    }

    private fun createContent(context: Context): View {
        val view = LayoutInflater.from(context).inflate(R.layout.lf_folder_style_dialog, null)
        val scroll = view as ScrollView
        val preview = view.findViewById<ImageView>(R.id.folderStylePreview)
        val colors = view.findViewById<WrapGridLayout>(R.id.folderStyleColors)
        val search = view.findViewById<EditText>(R.id.folderStyleSearch)
        val icons = view.findViewById<WrapGridLayout>(R.id.folderStyleIcons)
        val noMatch = view.findViewById<TextView>(R.id.folderStyleNoMatch)

        val swatches = (listOf<FolderColor?>(null) + FolderColor.entries).map { color ->
            color to createButton(
                context,
                context.getString(color?.nameRes ?: R.string.lf_folder_color_default)
            )
        }
        val cells = (listOf<FolderIcon?>(null) + FolderIcon.entries).map { icon ->
            icon to createButton(
                context, context.getString(icon?.nameRes ?: R.string.lf_folder_icon_none)
            )
        }

        fun update() {
            FolderStyles.applyTo(preview, args.keys.first())
            // Marked only when all the folders already share it.
            val currentColors = args.keys.map { FolderStyles.colorOf(it) }.distinct()
            for ((color, button) in swatches) {
                button.isSelected = currentColors.size == 1 && currentColors[0] == color
                button.setImageDrawable(createSwatch(context, color, button.isSelected))
            }
            val currentIcons = args.keys.map { FolderStyles.iconOf(it) }.distinct()
            for ((icon, button) in cells) {
                button.isSelected = currentIcons.size == 1 && currentIcons[0] == icon
                button.setImageDrawable(
                    createGlyph(
                        context, icon?.iconRes ?: R.drawable.directory_icon_white_24dp,
                        button.isSelected
                    )
                )
            }
        }

        colors.maxColumns = COLOR_COLUMNS
        for ((color, button) in swatches) {
            button.setOnClickListener {
                FolderStyles.setColor(args.keys, color)
                update()
            }
            colors.addView(button)
        }
        for ((icon, button) in cells) {
            button.background = createSelectionBackground(context)
            button.setOnClickListener {
                FolderStyles.setIcon(args.keys, icon)
                update()
            }
            icons.addView(button)
        }

        search.doAfterTextChanged { editable ->
            val query = editable?.toString().orEmpty()
            val isSearching = query.isNotBlank()
            // Results must not make the dialog jump in height with every letter.
            if (isSearching && icons.minimumHeight == 0) {
                icons.minimumHeight = icons.height
            }
            var found = false
            for ((icon, button) in cells) {
                val matches = if (icon == null) {
                    !isSearching
                } else {
                    FolderIconSearch.matches(query, context.getString(icon.nameRes), icon.keywords)
                }
                button.isVisible = matches
                found = found || matches
            }
            noMatch.isVisible = !found
            if (!found) {
                icons.minimumHeight = 0
            }
            if (isSearching) {
                // The results belong above the keyboard.
                scroll.post { scroll.smoothScrollTo(0, search.top) }
            }
        }
        update()
        return view
    }

    private fun createButton(context: Context, name: String): ImageButton =
        ImageButton(context).apply {
            background = createRipple(context, null)
            scaleType = ImageView.ScaleType.CENTER
            setPadding(0, 0, 0, 0)
            contentDescription = name
            TooltipCompat.setTooltipText(this, name)
        }

    private fun createRipple(context: Context, content: Drawable?): Drawable {
        val ripple = MaterialColors.getColor(
            context, androidx.appcompat.R.attr.colorControlHighlight, Color.GRAY
        )
        // The mask needs a colour of its own, or nothing of the ripple shows.
        val mask = InsetDrawable(
            GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.WHITE)
            },
            context.dpToDimensionPixelSize(4)
        )
        return RippleDrawable(ColorStateList.valueOf(ripple), content, mask)
    }

    private fun createSelectionBackground(context: Context): Drawable {
        val circle = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(ColorUtils.setAlphaComponent(accentColor(context), SELECTION_ALPHA))
        }
        val states = StateListDrawable().apply {
            addState(
                intArrayOf(android.R.attr.state_selected),
                InsetDrawable(circle, context.dpToDimensionPixelSize(4))
            )
        }
        return createRipple(context, states)
    }

    @ColorInt
    private fun accentColor(context: Context): Int =
        MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, Color.GRAY)

    @ColorInt
    private fun controlColor(context: Context): Int =
        MaterialColors.getColor(context, androidx.appcompat.R.attr.colorControlNormal, Color.GRAY)

    private fun createGlyph(context: Context, @DrawableRes iconRes: Int, checked: Boolean): Drawable =
        context.getDrawableCompat(iconRes).mutate().apply {
            setTint(if (checked) accentColor(context) else controlColor(context))
        }

    /** A 40dp circle in [color], or an empty ring for the default one. */
    private fun createSwatch(context: Context, color: FolderColor?, checked: Boolean): Drawable {
        val size = context.dpToDimensionPixelSize(40)
        val circle = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            if (color != null) {
                setColor(color.argb)
            } else {
                setColor(Color.TRANSPARENT)
                setStroke(context.dpToDimensionPixelSize(2), controlColor(context))
            }
            setSize(size, size)
        }
        if (!checked) {
            return circle
        }
        val check = context.getDrawableCompat(R.drawable.check_icon_control_normal_24dp).mutate()
            .apply { setTint(if (color != null) Color.WHITE else controlColor(context)) }
        val checkSize = context.dpToDimensionPixelSize(24)
        return LayerDrawable(arrayOf(circle, check)).apply {
            setLayerSize(0, size, size)
            setLayerSize(1, checkSize, checkSize)
            setLayerGravity(0, Gravity.CENTER)
            setLayerGravity(1, Gravity.CENTER)
        }
    }

    companion object {
        // Nine colours with the default one, five and four.
        private const val COLOR_COLUMNS = 5

        private const val SELECTION_ALPHA = 0x33

        fun show(paths: Collection<Path>, fragment: Fragment) {
            FolderColorDialogFragment()
                .putArgs(Args(paths.map { FolderStyles.key(it) }))
                .show(fragment)
        }
    }

    @Parcelize
    class Args(val keys: List<String>) : ParcelableArgs
}
