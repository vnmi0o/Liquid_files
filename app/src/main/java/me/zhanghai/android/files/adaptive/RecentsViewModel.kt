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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.zhanghai.android.files.R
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
    private var mode = loadMode()
    private var wantedSource: String? = null
    private var data: RecentsData? = null

    private val _state = MutableLiveData(RecentsState(mode))
    val state: LiveData<RecentsState> get() = _state

    private var loadJob: Job? = null
    private var isReloadRequested = false

    // Only touched by the one load that runs at a time.
    private val appLabels = HashMap<String, String?>()

    /** Null shows the files of every app. */
    fun setSource(key: String?) {
        if (wantedSource == key) {
            return
        }
        wantedSource = key
        publish()
    }

    fun setMode(mode: RecentsMode) {
        if (this.mode == mode) {
            return
        }
        this.mode = mode
        PreferenceManager.getDefaultSharedPreferences(application).edit()
            .putString(KEY_MODE, mode.name).apply()
        publish()
    }

    /**
     * Keeps the previous list on screen until the new one is ready. Loads never overlap, as their
     * blocking work cannot be cancelled: a call during one makes it run once more.
     */
    fun refresh() {
        isReloadRequested = true
        if (loadJob?.isActive == true) {
            return
        }
        loadJob = viewModelScope.launch {
            while (isReloadRequested) {
                isReloadRequested = false
                data = withContext(Dispatchers.IO) { load() }
                publish()
            }
        }
    }

    /** Filtering what is loaded is cheap enough to do on the spot, so switching is immediate. */
    private fun publish() {
        val data = data
        _state.value = if (data == null) {
            RecentsState(mode)
        } else {
            RecentsContent.state(data, mode, wantedSource)
        }
    }

    private fun load(): RecentsData {
        val showHidden = Settings.FILE_LIST_SHOW_HIDDEN_FILES.valueCompat
        // More than are shown, so that one app's files do not thin out to a few.
        val files = RecentFilesQuery.load(application, SOURCE_POOL, withSource = true)
        @Suppress("DEPRECATION")
        val storageRoot = Environment.getExternalStorageDirectory().path
        val folders = RecentFolderFilter.filter(VisitedFolders.entries(), storageRoot, showHidden) {
            File(it).list()
        }
        return RecentsData(files, folders, RecentsContent.choices(files, ::sourceLabel))
    }

    private fun sourceLabel(key: String): String? =
        when (key) {
            RecentOwners.SCREENSHOTS ->
                application.getString(R.string.lf_recents_source_screenshots)
            RecentOwners.SAVED -> application.getString(R.string.lf_recents_source_saved)
            RecentOwners.DOWNLOADS -> application.getString(R.string.lf_recents_source_downloads)
            else -> appLabels.getOrPut(key) {
                runCatching {
                    val packageManager = application.packageManager
                    packageManager.getApplicationLabel(packageManager.getApplicationInfo(key, 0))
                        .toString()
                }.getOrNull()
            }
        }

    companion object {
        private const val KEY_MODE = "lf_recents_mode"
        private const val SOURCE_POOL = 300
    }
}
