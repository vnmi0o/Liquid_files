/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.folderstyle

import androidx.annotation.ColorInt
import androidx.annotation.StringRes
import me.zhanghai.android.files.R

/**
 * The colours a folder can be given. One fixed value each, in every theme: a colour the user chose
 * stays that colour. They are muted and mid-toned so that they read on white and on black.
 *
 * [key] is what gets stored, so it must never change.
 */
enum class FolderColor(
    val key: String,
    @ColorInt val argb: Int,
    @StringRes val nameRes: Int
) {
    RED("red", 0xFFCF6A64.toInt(), R.string.lf_folder_color_red),
    ORANGE("orange", 0xFFD4884A.toInt(), R.string.lf_folder_color_orange),
    YELLOW("yellow", 0xFFBC9A36.toInt(), R.string.lf_folder_color_yellow),
    GREEN("green", 0xFF5C9E68.toInt(), R.string.lf_folder_color_green),
    TEAL("teal", 0xFF43999F.toInt(), R.string.lf_folder_color_teal),
    BLUE("blue", 0xFF5A8AD2.toInt(), R.string.lf_folder_color_blue),
    PURPLE("purple", 0xFF9877C4.toInt(), R.string.lf_folder_color_purple),
    GREY("grey", 0xFF85858D.toInt(), R.string.lf_folder_color_grey);

    companion object {
        fun fromKey(key: String?): FolderColor? = entries.firstOrNull { it.key == key }
    }
}
