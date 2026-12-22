/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import android.content.Context
import androidx.core.content.edit
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.zhanghai.android.files.adaptive.LargeFile
import me.zhanghai.android.files.adaptive.LargestFilesQuery
import me.zhanghai.android.files.adaptive.RecentEntry
import me.zhanghai.android.files.adaptive.RecentFilesQuery
import me.zhanghai.android.files.app.application
import me.zhanghai.android.files.trash.TrashManager

class HomeViewModel : ViewModel() {
    private val preferences = application.getSharedPreferences(CACHE_NAME, Context.MODE_PRIVATE)

    private val _snapshot = MutableLiveData<StorageSnapshot?>(
        SnapshotCodec.decode(preferences.getString(CACHE_KEY, null))
    )
    val snapshot: LiveData<StorageSnapshot?> get() = _snapshot

    private val _refreshing = MutableLiveData(false)
    val refreshing: LiveData<Boolean> get() = _refreshing

    private val _recent = MutableLiveData<List<RecentEntry>>()
    val recent: LiveData<List<RecentEntry>> get() = _recent

    private val _largest = MutableLiveData<List<LargeFile>>()
    val largest: LiveData<List<LargeFile>> get() = _largest

    private val _trashSize = MutableLiveData<Long?>(null)
    val trashSize: LiveData<Long?> get() = _trashSize

    private var job: Job? = null

    private var trashJob: Job? = null

    /** Apart from [refresh], so that a change to the Trash does not rescan the whole storage. */
    fun refreshTrashSize() {
        trashJob?.cancel()
        if (!TrashManager.isEnabled) {
            return
        }
        trashJob = viewModelScope.launch {
            _trashSize.value = withContext(Dispatchers.IO) { TrashManager.size() }
        }
    }

    /** Shows the cached numbers straight away; a newer call cancels a scan still running. */
    fun refresh(delayMillis: Long = 0) {
        job?.cancel()
        _refreshing.value = true
        job = viewModelScope.launch(Dispatchers.IO) {
            try {
                delay(delayMillis)
                // The queries are blocking, so a cancelled scan only notices at these checks.
                val result = StorageScanner.scan(application)
                ensureActive()
                preferences.edit { putString(CACHE_KEY, SnapshotCodec.encode(result)) }
                _snapshot.postValue(result)
                val recent = RecentFilesQuery.load(application, RECENT_COUNT)
                val largest = LargestFilesQuery.load(application, LARGEST_COUNT)
                ensureActive()
                _recent.postValue(recent)
                _largest.postValue(largest)
            } finally {
                // A newer refresh owns the flag once this one has been cancelled.
                if (isActive) {
                    _refreshing.postValue(false)
                }
            }
        }
    }

    companion object {
        const val CACHE_NAME = "home_storage_cache"
        private const val RECENT_COUNT = 5
        private const val LARGEST_COUNT = 5
        private const val CACHE_KEY = "snapshot"
    }
}
