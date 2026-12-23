/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.sync

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException

sealed class SyncSettingsState {
    object Loading : SyncSettingsState()
    class Failed(val error: SyncException) : SyncSettingsState()
    class Loaded(val data: SyncSettingsData) : SyncSettingsState()
}

/** The settings of one folder, one device or Syncthing itself. Each change is saved at once. */
class SyncSettingsViewModel(
    private val client: SyncClient,
    private val target: SyncSettingsTarget
) : ViewModel() {
    private val _state = MutableLiveData<SyncSettingsState>(SyncSettingsState.Loading)
    val state: LiveData<SyncSettingsState>
        get() = _state

    /** A change that failed; null once it has been shown. */
    val error = MutableLiveData<SyncException?>()

    private val mutex = Mutex()
    private var waitingChanges = 0

    init {
        load()
    }

    fun load() {
        viewModelScope.launch { mutex.withLock { reload() } }
    }

    fun change(action: SyncClient.() -> Unit) {
        waitingChanges++
        viewModelScope.launch {
            // Leaving the screen must not drop a change that is waiting for its turn.
            withContext(NonCancellable) {
                mutex.withLock {
                    try {
                        withContext(Dispatchers.IO) { client.action() }
                    } catch (e: Exception) {
                        error.value = failure(e)
                    }
                    waitingChanges--
                    // Also after a failure, so that the screen shows what is really set.
                    if (waitingChanges == 0) {
                        reload()
                    }
                }
            }
        }
    }

    /** Null if it could not be read, which [error] then says. */
    suspend fun <T : Any> query(action: SyncClient.() -> T): T? =
        try {
            withContext(Dispatchers.IO) { client.action() }
        } catch (e: Exception) {
            error.value = failure(e)
            null
        }

    private suspend fun reload() {
        val newState: SyncSettingsState = try {
            SyncSettingsState.Loaded(
                withContext(Dispatchers.IO) { client.loadSettings(target) }
            )
        } catch (e: Exception) {
            SyncSettingsState.Failed(failure(e))
        }
        // A change that is waiting loads again when it is done; until then this is out of date.
        if (waitingChanges == 0) {
            _state.value = newState
        }
    }

    private fun failure(e: Exception): SyncException =
        when (e) {
            is SyncException -> e
            is JSONException, is SecurityException ->
                SyncException(SyncException.Kind.FAILED, e.message, e)
            else -> throw e
        }
}
