/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.os.Environment
import androidx.lifecycle.LiveData
import androidx.preference.PreferenceManager
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import me.zhanghai.android.files.app.application
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.util.valueCompat
import java.io.File

private fun loadMode(): RecentsMode =
    PreferenceManager.getDefaultSharedPreferences(application)
        .getString("lf_recents_mode", null)
        ?.let { name -> RecentsMode.values().firstOrNull { it.name == name } }
        ?: RecentsMode.ALL

class RecentsViewModel : ViewModel() {
    private val _entries = MutableLiveData<List<RecentEntry>>()
    val entries: LiveData<List<RecentEntry>> get() = _entries

    private var job: Job? = null

    private val _mode = MutableLiveData(loadMode())
    val mode: LiveData<RecentsMode> get() = _mode

    private val _sources = MutableLiveData(RecentSources())
    val sources: LiveData<RecentSources> get() = _sources

    private var selectedSource: String? = null

    /** Null shows the files of every app. */
    fun setSource(packageName: String?) {
        if (selectedSource == packageName) {
            return
        }
        selectedSource = packageName
        refresh()
    }

    fun setMode(mode: RecentsMode) {
        if (_mode.value == mode) {
            return
        }
        _mode.value = mode
        PreferenceManager.getDefaultSharedPreferences(application).edit()
            .putString(KEY_MODE, mode.name).apply()
        refresh()
    }

    /** Keeps the previous list on screen until the new one is ready; a newer call cancels this. */
    fun refresh() {
        job?.cancel()
        val mode = _mode.value ?: RecentsMode.ALL
        val wantedSource = selectedSource
        job = viewModelScope.launch(Dispatchers.IO) {
            val showHidden = Settings.FILE_LIST_SHOW_HIDDEN_FILES.valueCompat
            // More than are shown, so that one app's files do not thin out to a few.
            val recentFiles = RecentFilesQuery.load(application, SOURCE_POOL, withSource = true)
            val choices = if (mode == RecentsMode.FOLDERS) emptyList() else sourcesOf(recentFiles)
            // A single app is nothing to choose between.
            val sources = if (choices.size > 1) choices else emptyList()
            val selected = wantedSource?.takeIf { wanted ->
                sources.any { it.packageName == wanted }
            }
            val files = recentFiles
                .filter { selected == null || it.sourcePackage == selected }
                .take(FILE_LIMIT)
            // Folders are not made by an app.
            val folders = if (selected != null) {
                emptyList()
            } else {
                @Suppress("DEPRECATION")
                val storageRoot = Environment.getExternalStorageDirectory().path
                RecentFolderFilter.filter(VisitedFolders.entries(), storageRoot, showHidden) {
                    File(it).list()
                }
            }
            ensureActive()
            _sources.postValue(RecentSources(sources, selected))
            _entries.postValue(RecentsMerger.merge(files, folders, TOTAL_LIMIT, mode))
        }
    }

    /** The apps behind [files], the most recently active first; those without a name are left out. */
    private fun sourcesOf(files: List<RecentEntry>): List<RecentSource> {
        val packageManager = application.packageManager
        return files.mapNotNull { it.sourcePackage }.distinct().mapNotNull { packageName ->
            runCatching {
                val info = packageManager.getApplicationInfo(packageName, 0)
                RecentSource(packageName, packageManager.getApplicationLabel(info).toString())
            }.getOrNull()
        }.take(MAX_SOURCES)
    }

    companion object {
        private const val KEY_MODE = "lf_recents_mode"
        private const val FILE_LIMIT = 60
        private const val SOURCE_POOL = 300
        private const val MAX_SOURCES = 8
        private const val TOTAL_LIMIT = 80
    }
}
