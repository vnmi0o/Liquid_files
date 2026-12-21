/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import me.zhanghai.android.files.app.application
import java.io.File

class RecentsViewModel : ViewModel() {
    private val _entries = MutableLiveData<List<RecentEntry>>()
    val entries: LiveData<List<RecentEntry>> get() = _entries

    private var job: Job? = null

    /** Keeps the previous list on screen until the new one is ready; a newer call cancels this. */
    fun refresh() {
        job?.cancel()
        job = viewModelScope.launch(Dispatchers.IO) {
            val files = RecentFilesQuery.load(application, FILE_LIMIT)
            val folders = VisitedFolders.entries().filter { File(it.path).isDirectory }
            ensureActive()
            _entries.postValue(RecentsMerger.merge(files, folders, TOTAL_LIMIT))
        }
    }

    companion object {
        private const val FILE_LIMIT = 60
        private const val TOTAL_LIMIT = 80
    }
}
