/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.folderstyle

import android.content.res.Configuration
import android.view.View
import android.widget.ImageView
import androidx.annotation.ColorInt
import androidx.core.content.edit
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.google.android.material.color.MaterialColors
import java8.nio.file.Path
import me.zhanghai.android.files.R
import me.zhanghai.android.files.app.application
import me.zhanghai.android.files.app.defaultSharedPreferences
import me.zhanghai.android.files.provider.linux.isLinuxPath
import me.zhanghai.android.files.shortcut.FileShortcuts
import me.zhanghai.android.files.ui.FolderTint

/**
 * The colours and icons the user gave folders. Read from preferences once and answered from memory after
 * that, so binding a row never touches the disk. Safe to call from file jobs.
 */
object FolderStyles {
    private val preferenceKey by lazy { application.getString(R.string.pref_key_folder_styles) }

    @Volatile
    private var loaded: Map<String, FolderStyle>? = null

    private val styles: Map<String, FolderStyle>
        get() = loaded ?: synchronized(this) {
            loaded ?: FolderStyleMap.decode(
                defaultSharedPreferences.getStringSet(preferenceKey, null).orEmpty()
            ).also { loaded = it }
        }

    private val changes = MutableLiveData<Map<String, FolderStyle>>()

    /** Emits after a change, so that whatever shows folders can redraw them. */
    val liveData: LiveData<Map<String, FolderStyle>>
        get() = changes

    /** Local folders are known by their path; others need the whole URI to stay distinct. */
    fun key(path: Path): String = if (path.isLinuxPath) path.toString() else path.toUri().toString()

    fun colorOf(path: Path): FolderColor? {
        val styles = styles
        return if (styles.isEmpty()) null else FolderColor.fromKey(styles[key(path)]?.color)
    }

    /** Whether anything is remembered for the folder at [path] itself. */
    fun has(path: Path): Boolean {
        val styles = styles
        return styles.isNotEmpty() && key(path) in styles
    }

    /** By [key]; a local path is its own key. */
    fun colorOf(key: String): FolderColor? = FolderColor.fromKey(styles[key]?.color)

    fun iconOf(path: Path): FolderIcon? {
        val styles = styles
        return if (styles.isEmpty()) null else FolderIcon.fromKey(styles[key(path)]?.icon)
    }

    /** By [key]; a local path is its own key. */
    fun iconOf(key: String): FolderIcon? = FolderIcon.fromKey(styles[key]?.icon)

    /**
     * Draws the folder at [path] into [view], which otherwise shows
     * R.drawable.file_directory_thumbnail.
     */
    fun applyTo(view: ImageView, path: Path) {
        show(view, iconColor(view, path), iconOf(path))
    }

    /** By [key]; a local path is its own key. */
    fun applyTo(view: ImageView, key: String) {
        show(view, iconColor(view, key), iconOf(key))
    }

    /** The small one-colour folder of plain lists, by [key]. */
    fun applyGlyph(view: ImageView, key: String) {
        view.setImageResource(iconOf(key)?.iconRes ?: R.drawable.directory_icon_white_24dp)
        view.setColorFilter(
            colorOf(key)?.argb
                ?: MaterialColors.getColor(view, androidx.appcompat.R.attr.colorControlNormal)
        )
    }

    private fun show(view: ImageView, @ColorInt color: Int, icon: FolderIcon?) {
        val current = view.drawable as? FolderIconDrawable
        if (icon != null) {
            // The drawable has two colours of its own, which a filter would flatten.
            view.clearColorFilter()
            if (current == null || current.icon != icon || current.color != color) {
                view.setImageDrawable(FolderIconDrawable(view.context, icon, color))
            }
        } else {
            if (current != null) {
                view.setImageResource(R.drawable.file_directory_thumbnail)
            }
            view.setColorFilter(color)
        }
    }

    /** The colour of the icon of the folder at [path]: the chosen one, or else the theme's. */
    @ColorInt
    fun iconColor(view: View, path: Path): Int = colorOf(path)?.argb ?: themeColor(view)

    @ColorInt
    fun iconColor(view: View, localPath: String): Int =
        colorOf(localPath)?.argb ?: themeColor(view)

    @ColorInt
    private fun themeColor(view: View): Int =
        FolderTint.soften(
            MaterialColors.getColor(view, androidx.appcompat.R.attr.colorPrimary),
            (view.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        )

    /** Null [color] goes back to the default. */
    fun setColor(keys: Collection<String>, color: FolderColor?) {
        update { FolderStyleMap.set(it, keys, FolderStyle.COLOR, color?.key) }
        FileShortcuts.restyled(keys)
    }

    /** Null [icon] is the plain folder. */
    fun setIcon(keys: Collection<String>, icon: FolderIcon?) {
        update { FolderStyleMap.set(it, keys, FolderStyle.ICON, icon?.key) }
        FileShortcuts.restyled(keys)
    }

    /** A rename or move to a place that did not exist. */
    fun moved(source: Path, target: Path) {
        update {
            if (it.isEmpty()) it else FolderStyleMap.moved(it, key(source), key(target), true)
        }
        // Also called for files, whose pinned shortcuts follow them too.
        FileShortcuts.moved(key(source), key(target))
    }

    /** The contents of [source] went into [target], which keeps its own style if it has one. */
    fun merged(source: Path, target: Path) {
        update {
            if (it.isEmpty()) it else FolderStyleMap.moved(it, key(source), key(target), false)
        }
        FileShortcuts.moved(key(source), key(target))
    }

    /** A folder was deleted, or a new one made where one may have been before. */
    fun removed(path: Path) {
        update { if (it.isEmpty()) it else FolderStyleMap.removed(it, key(path)) }
    }

    @Synchronized
    private fun update(change: (Map<String, FolderStyle>) -> Map<String, FolderStyle>) {
        val old = styles
        val new = change(old)
        if (new == old) {
            return
        }
        loaded = new
        defaultSharedPreferences.edit { putStringSet(preferenceKey, FolderStyleMap.encode(new)) }
        changes.postValue(new)
    }
}
