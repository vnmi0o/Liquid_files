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

    private var rescan = false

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

    /**
     * Shows the cached numbers straight away. One scan runs at a time, because a blocking query
     * cannot be cancelled: a call made during a scan asks for one more after it.
     */
    fun refresh(delayMillis: Long = 0) {
        rescan = true
        if (job?.isActive == true) {
            return
        }
        job = viewModelScope.launch {
            _refreshing.value = true
            delay(delayMillis)
            while (rescan) {
                rescan = false
                _snapshot.value = withContext(Dispatchers.IO) {
                    StorageScanner.scan(application).also { result ->
                        preferences.edit { putString(CACHE_KEY, SnapshotCodec.encode(result)) }
                    }
                }
                _recent.value = withContext(Dispatchers.IO) {
                    RecentFilesQuery.load(application, RECENT_COUNT)
                }
                _largest.value = withContext(Dispatchers.IO) {
                    LargestFilesQuery.load(application, LARGEST_COUNT)
                }
            }
            _refreshing.value = false
        }
    }

    companion object {
        const val CACHE_NAME = "home_storage_cache"
        private const val RECENT_COUNT = 8
        private const val LARGEST_COUNT = 8
        private const val CACHE_KEY = "snapshot"
    }
}
