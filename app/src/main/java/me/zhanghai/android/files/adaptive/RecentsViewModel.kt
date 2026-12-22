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
        job = viewModelScope.launch(Dispatchers.IO) {
            val showHidden = Settings.FILE_LIST_SHOW_HIDDEN_FILES.valueCompat
            val files = RecentFilesQuery.load(application, FILE_LIMIT)
            @Suppress("DEPRECATION")
            val storageRoot = Environment.getExternalStorageDirectory().path
            val folders = RecentFolderFilter.filter(
                VisitedFolders.entries(), storageRoot, showHidden
            ) { File(it).list() }
            ensureActive()
            _entries.postValue(RecentsMerger.merge(files, folders, TOTAL_LIMIT, mode))
        }
    }

    companion object {
        private const val KEY_MODE = "lf_recents_mode"
        private const val FILE_LIMIT = 60
        private const val TOTAL_LIMIT = 80
    }
}
