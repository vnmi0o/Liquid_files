/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.trash

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class TrashViewModel : ViewModel() {
    private val mutableEntries = MutableLiveData<List<TrashEntry>>()
    val entries: LiveData<List<TrashEntry>>
        get() = mutableEntries

    /** Exactly what the open confirmation is about; later arrivals are never deleted with it. */
    var entriesToDelete: List<TrashEntry> = emptyList()

    private var job: Job? = null

    fun load() {
        job?.cancel()
        job = viewModelScope.launch {
            mutableEntries.value = withContext(Dispatchers.IO) { TrashManager.list() }
        }
    }
}
