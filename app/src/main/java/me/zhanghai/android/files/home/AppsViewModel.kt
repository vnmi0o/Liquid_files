/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.zhanghai.android.files.app.application

class AppsViewModel : ViewModel() {
    class State(val apps: List<AppItem>, val hasUsageAccess: Boolean)

    private val _state = MutableLiveData<State>()
    val state: LiveData<State> get() = _state

    private var job: Job? = null

    /** The previous list stays up while the new one loads. */
    fun refresh() {
        job?.cancel()
        job = viewModelScope.launch {
            _state.value = withContext(Dispatchers.IO) {
                val hasUsageAccess = InstalledApps.hasUsageAccess(application)
                State(InstalledApps.load(application, hasUsageAccess), hasUsageAccess)
            }
        }
    }
}
