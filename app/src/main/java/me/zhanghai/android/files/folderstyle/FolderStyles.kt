/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.folderstyle

import android.content.res.Configuration
import android.view.View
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
import me.zhanghai.android.files.ui.FolderTint

/**
 * The colours the user gave folders. Read from preferences once and answered from memory after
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
    }

    /** A rename or move to a place that did not exist. */
    fun moved(source: Path, target: Path) {
        update {
            if (it.isEmpty()) it else FolderStyleMap.moved(it, key(source), key(target), true)
        }
    }

    /** The contents of [source] went into [target], which keeps its own style if it has one. */
    fun merged(source: Path, target: Path) {
        update {
            if (it.isEmpty()) it else FolderStyleMap.moved(it, key(source), key(target), false)
        }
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
