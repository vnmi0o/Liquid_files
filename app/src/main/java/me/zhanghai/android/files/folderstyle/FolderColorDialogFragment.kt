/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.folderstyle

import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.fragment.app.Fragment
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java8.nio.file.Path
import kotlinx.parcelize.Parcelize
import me.zhanghai.android.files.R
import me.zhanghai.android.files.util.ParcelableArgs
import me.zhanghai.android.files.util.args
import me.zhanghai.android.files.util.dpToDimensionPixelSize
import me.zhanghai.android.files.util.putArgs
import me.zhanghai.android.files.util.show

/** Picks the colour of one or several folders. */
class FolderColorDialogFragment : AppCompatDialogFragment() {
    private val args by args<Args>()

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val builder = MaterialAlertDialogBuilder(requireContext(), theme)
        return builder
            .setTitle(R.string.lf_folder_color)
            .setView(createSwatches(builder.context))
            .setNeutralButton(R.string.lf_folder_color_default) { _, _ ->
                FolderStyles.setColor(args.keys, null)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .create()
    }

    private fun createSwatches(context: Context): View {
        // Marked only when all the folders already share it.
        val current = args.keys.map { FolderStyles.colorOf(it) }.distinct().singleOrNull()
        val grid = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val horizontal = context.dpToDimensionPixelSize(16)
            setPadding(horizontal, context.dpToDimensionPixelSize(12), horizontal, 0)
        }
        for (colors in FolderColor.entries.chunked(COLUMNS)) {
            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            for (color in colors) {
                row.addView(
                    createSwatch(context, color, color == current),
                    LinearLayout.LayoutParams(0, context.dpToDimensionPixelSize(56), 1f)
                )
            }
            grid.addView(row)
        }
        return ScrollView(context).apply { addView(grid) }
    }

    private fun createSwatch(context: Context, color: FolderColor, checked: Boolean): View =
        ImageButton(context).apply {
            val circle = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(color.argb)
            }
            val ripple = MaterialColors.getColor(
                context, androidx.appcompat.R.attr.colorControlHighlight, Color.GRAY
            )
            // A 40dp circle in a cell that is at least 48dp to touch.
            val size = context.dpToDimensionPixelSize(40)
            circle.setSize(size, size)
            background = RippleDrawable(
                ColorStateList.valueOf(ripple), null,
                InsetDrawable(
                    GradientDrawable().apply { shape = GradientDrawable.OVAL },
                    context.dpToDimensionPixelSize(4)
                )
            )
            scaleType = ImageView.ScaleType.CENTER
            setPadding(0, 0, 0, 0)
            val check = if (checked) {
                context.getDrawable(R.drawable.check_icon_control_normal_24dp)!!.mutate()
                    .apply { setTint(Color.WHITE) }
            } else {
                null
            }
            setImageDrawable(
                if (check == null) {
                    circle
                } else {
                    val checkSize = context.dpToDimensionPixelSize(24)
                    LayerDrawable(arrayOf(circle, check)).apply {
                        setLayerSize(0, size, size)
                        setLayerSize(1, checkSize, checkSize)
                        setLayerGravity(0, Gravity.CENTER)
                        setLayerGravity(1, Gravity.CENTER)
                    }
                }
            )
            isSelected = checked
            contentDescription = context.getString(color.nameRes)
            setOnClickListener {
                FolderStyles.setColor(args.keys, color)
                dismiss()
            }
        }

    companion object {
        private const val COLUMNS = 4

        fun show(paths: Collection<Path>, fragment: Fragment) {
            FolderColorDialogFragment()
                .putArgs(Args(paths.map { FolderStyles.key(it) }))
                .show(fragment)
        }
    }

    @Parcelize
    class Args(val keys: List<String>) : ParcelableArgs
}
