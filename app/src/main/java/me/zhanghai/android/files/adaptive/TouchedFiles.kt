/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import androidx.core.content.edit
import java8.nio.file.Path
import me.zhanghai.android.files.app.application
import me.zhanghai.android.files.compat.PreferenceManagerCompat

data class TouchedFile(val path: String, val millis: Long)

/**
 * Files opened, renamed or moved here, none of which changes what the media index says of them.
 * Safe from any thread.
 */
object TouchedFiles {
    private const val MAX_FILES = 100
    private const val KEY = "touched_files"

    // Shares the preferences file of the visited folders, which the backup rules leave out.
    private val preferences by lazy {
        application.getSharedPreferences(
            "${PreferenceManagerCompat.getDefaultSharedPreferencesName(application)
            }_visited_folders", PreferenceManagerCompat.defaultSharedPreferencesMode
        )
    }

    @Synchronized
    fun record(path: Path, nowMillis: Long = System.currentTimeMillis()) {
        if (path.toUri().scheme != "file") {
            return
        }
        val updated = RecentList.record(
            decode(preferences.getString(KEY, null)), TouchedFile(path.toString(), nowMillis),
            MAX_FILES
        ) { it.path }
        preferences.edit { putString(KEY, encode(updated)) }
    }

    fun entries(): List<RecentEntry> =
        decode(preferences.getString(KEY, null))
            .map { RecentEntry(it.path, false, it.millis) }

    // A name can hold a line break, but it is too rare to be worth escaping: it is left out.
    fun encode(files: List<TouchedFile>): String =
        files.filter { '\n' !in it.path }.joinToString("\n") { "${it.millis}\t${it.path}" }

    fun decode(text: String?): List<TouchedFile> =
        text.orEmpty().split('\n').mapNotNull { line ->
            val millis = line.substringBefore('\t').toLongOrNull() ?: return@mapNotNull null
            TouchedFile(line.substringAfter('\t'), millis)
        }
}
