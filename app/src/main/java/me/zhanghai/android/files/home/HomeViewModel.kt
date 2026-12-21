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
import kotlinx.coroutines.launch
import me.zhanghai.android.files.app.application

class HomeViewModel : ViewModel() {
    private val preferences = application.getSharedPreferences(CACHE_NAME, Context.MODE_PRIVATE)

    private val _snapshot = MutableLiveData<StorageSnapshot?>(
        SnapshotCodec.decode(preferences.getString(CACHE_KEY, null))
    )
    val snapshot: LiveData<StorageSnapshot?> get() = _snapshot

    private val _refreshing = MutableLiveData(false)
    val refreshing: LiveData<Boolean> get() = _refreshing

    private var job: Job? = null

    /** Shows the cached numbers straight away; a newer call cancels a scan still running. */
    fun refresh() {
        job?.cancel()
        _refreshing.value = true
        job = viewModelScope.launch(Dispatchers.IO) {
            try {
                val result = StorageScanner.scan(application)
                preferences.edit { putString(CACHE_KEY, SnapshotCodec.encode(result)) }
                _snapshot.postValue(result)
            } finally {
                _refreshing.postValue(false)
            }
        }
    }

    companion object {
        const val CACHE_NAME = "home_storage_cache"
        private const val CACHE_KEY = "snapshot"
    }
}
