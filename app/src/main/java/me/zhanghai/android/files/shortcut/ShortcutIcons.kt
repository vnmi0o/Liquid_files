/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.shortcut

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import java8.nio.file.Path
import me.zhanghai.android.files.R
import me.zhanghai.android.files.compat.getDrawableCompat
import me.zhanghai.android.files.file.MimeType
import me.zhanghai.android.files.file.iconRes
import me.zhanghai.android.files.folderstyle.FolderColor
import me.zhanghai.android.files.folderstyle.FolderIconDrawable
import me.zhanghai.android.files.folderstyle.FolderStyles
import me.zhanghai.android.files.home.CategoryColors
import kotlin.math.roundToInt

/**
 * The picture of a shortcut: the layer of an adaptive icon, which every launcher cuts to its own
 * shape. It is drawn once, so it looks the same in every theme.
 */
object ShortcutIcons {
    private const val BACKGROUND = 0xFFF5F5F5.toInt()

    // An adaptive icon is 108dp, of which launchers are sure to show the middle 66dp circle.
    private const val ICON_DP = 108
    private const val FOLDER_WIDTH_DP = 50
    private const val FILE_SIZE_DP = 46
    private const val MAX_SIZE = 432

    fun create(context: Context, path: Path, mimeType: MimeType): Bitmap {
        // Colours of the light theme, whatever is in force now: the background is always light.
        val configuration = Configuration(context.resources.configuration).apply {
            uiMode = uiMode and Configuration.UI_MODE_NIGHT_MASK.inv() or
                Configuration.UI_MODE_NIGHT_NO
        }
        val dayContext = context.createConfigurationContext(configuration)
        val size = (ICON_DP * context.resources.displayMetrics.density).roundToInt()
            .coerceAtMost(MAX_SIZE)
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(BACKGROUND)
        if (mimeType == MimeType.DIRECTORY) {
            val width = size * FOLDER_WIDTH_DP / ICON_DP
            // The folder is 24 by 20.
            drawCentered(canvas, folder(dayContext, path), size, width, width * 20 / 24)
        } else {
            val side = size * FILE_SIZE_DP / ICON_DP
            drawCentered(canvas, fileType(dayContext, mimeType), size, side, side)
        }
        return bitmap
    }

    private fun folder(context: Context, path: Path): Drawable {
        // The default follows the theme in the app; a fixed picture needs a fixed colour.
        val color = (FolderStyles.colorOf(path) ?: FolderColor.BLUE).argb
        val icon = FolderStyles.iconOf(path)
        return if (icon != null) {
            FolderIconDrawable(context, icon, color)
        } else {
            context.getDrawableCompat(R.drawable.file_directory_thumbnail).mutate()
                .apply { setTint(color) }
        }
    }

    private fun fileType(context: Context, mimeType: MimeType): Drawable =
        context.getDrawableCompat(mimeType.iconRes).mutate().apply {
            CategoryColors.colorForMime(context, mimeType.value)?.let { setTint(it) }
        }

    private fun drawCentered(
        canvas: Canvas,
        drawable: Drawable,
        size: Int,
        width: Int,
        height: Int
    ) {
        val left = (size - width) / 2
        val top = (size - height) / 2
        drawable.setBounds(left, top, left + width, top + height)
        drawable.draw(canvas)
    }
}
