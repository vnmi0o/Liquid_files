/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.Observer
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.zhanghai.android.files.adaptive.LargeFile
import me.zhanghai.android.files.adaptive.LargestFilesQuery
import me.zhanghai.android.files.adaptive.RecentEntry
import me.zhanghai.android.files.adaptive.RecentFilesQuery
import me.zhanghai.android.files.app.application
import me.zhanghai.android.files.filejob.FileJobProgressStore
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.trash.TrashManager
import me.zhanghai.android.files.util.valueCompat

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

    // What the last scan was made with and when, and whether files have changed since.
    private var scanConditions: Pair<Boolean, Boolean>? = null
    private var scanTimeMillis = 0L
    private var haveFilesChanged = false

    private val filesObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            haveFilesChanged = true
        }
    }

    // The media database may only hear of the app's own changes a moment later.
    private val jobObserver = Observer<Int> { haveFilesChanged = true }

    init {
        application.contentResolver.registerContentObserver(
            MediaStore.Files.getContentUri("external"), true, filesObserver
        )
        FileJobProgressStore.finishedJobs.observeForever(jobObserver)
    }

    override fun onCleared() {
        application.contentResolver.unregisterContentObserver(filesObserver)
        FileJobProgressStore.finishedJobs.removeObserver(jobObserver)
    }

    /**
     * For coming back to Home: a scan reads the whole media database, so it is only made when there
     * may be something new.
     */
    fun refreshIfOutdated(delayMillis: Long = 0) {
        if (!haveFilesChanged && scanConditions == currentConditions() &&
            SystemClock.elapsedRealtime() - scanTimeMillis < MAX_AGE_MILLIS) {
            return
        }
        refresh(delayMillis)
    }

    /** Loads what Home shows ahead of its first visit. */
    fun preload() {
        if (_recent.value == null) {
            refresh()
        }
    }

    /** Whether hidden files are shown, and whether files can be read at all. */
    private fun currentConditions(): Pair<Boolean, Boolean> {
        val hasAccess = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(
                application, Manifest.permission.READ_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        }
        return Settings.FILE_LIST_SHOW_HIDDEN_FILES.valueCompat to hasAccess
    }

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
                haveFilesChanged = false
                scanConditions = currentConditions()
                scanTimeMillis = SystemClock.elapsedRealtime()
                // Side by side, so that the two short lists do not wait for the long scan.
                coroutineScope {
                    launch {
                        _recent.value = withContext(Dispatchers.IO) {
                            RecentFilesQuery.load(application, RECENT_COUNT)
                        }
                    }
                    launch {
                        _largest.value = withContext(Dispatchers.IO) {
                            LargestFilesQuery.load(application, LARGEST_COUNT)
                        }
                    }
                    _snapshot.value = withContext(Dispatchers.IO) {
                        StorageScanner.scan(application).also { result ->
                            preferences.edit { putString(CACHE_KEY, SnapshotCodec.encode(result)) }
                        }
                    }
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
        private const val MAX_AGE_MILLIS = 60_000L
    }
}
