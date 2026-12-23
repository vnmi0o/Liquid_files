/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.sync

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException

sealed class SyncState {
    object NotSetUp : SyncState()
    object Connecting : SyncState()
    class Failed(val kind: SyncException.Kind, val message: String?) : SyncState()
    class Connected(val overview: SyncOverview) : SyncState()
}

class SyncViewModel(application: Application) : AndroidViewModel(application) {
    private val store = SyncStore(application)
    private var client = store.load()?.let { SyncClient(it) }

    private val _state = MutableLiveData<SyncState>(
        if (client == null) SyncState.NotSetUp else SyncState.Connecting
    )
    val state: LiveData<SyncState>
        get() = _state

    /** A problem with something that was asked for; null once it has been shown. */
    val error = MutableLiveData<SyncState.Failed?>()

    private val mutex = Mutex()

    val address: String
        get() = client?.config?.address ?: SyncAddresses.DEFAULT

    val isSetUp: Boolean
        get() = client != null

    fun connect(address: String, apiKey: String) {
        val newClient = SyncClient(SyncConfig(address, apiKey))
        _state.value = SyncState.Connecting
        // Polling with the old key would cover up what went wrong with the new one.
        client = null
        viewModelScope.launch {
            mutex.withLock {
                try {
                    withContext(Dispatchers.IO) {
                        newClient.connect()
                        store.save(newClient.config)
                    }
                    client = newClient
                    load()
                } catch (e: Exception) {
                    _state.value = failure(e)
                }
            }
        }
    }

    /** Forgets the key and the certificate. */
    fun disconnect() {
        store.clear()
        client = null
        _state.value = SyncState.NotSetUp
    }

    suspend fun refresh() {
        // A slow answer must not queue up more requests behind it.
        if (!mutex.tryLock()) {
            return
        }
        try {
            load()
        } finally {
            mutex.unlock()
        }
    }

    private suspend fun load() {
        val client = client ?: return
        val state = try {
            SyncState.Connected(withContext(Dispatchers.IO) { client.overview() })
        } catch (e: Exception) {
            failure(e)
        }
        if (client === this.client) {
            _state.value = state
        }
    }

    /** Runs a change and shows its result. */
    fun perform(action: SyncClient.() -> Unit) {
        val client = client ?: return
        viewModelScope.launch {
            mutex.withLock {
                try {
                    withContext(Dispatchers.IO) { client.action() }
                } catch (e: Exception) {
                    error.value = failure(e)
                }
                load()
            }
        }
    }

    /** Outside the lock, as a scan can take long and the list should keep moving. */
    fun scan(folderId: String) {
        val client = client ?: return
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { client.scan(folderId) }
            } catch (e: Exception) {
                val failure = failure(e)
                // No answer yet only means that the scan goes on.
                if (failure.kind != SyncException.Kind.UNREACHABLE) {
                    error.value = failure
                }
            }
        }
    }

    private fun failure(e: Exception): SyncState.Failed =
        when (e) {
            is SyncException -> SyncState.Failed(e.kind, e.message)
            is JSONException, is java.io.IOException, is SecurityException ->
                SyncState.Failed(SyncException.Kind.FAILED, e.message)
            else -> throw e
        }
}
