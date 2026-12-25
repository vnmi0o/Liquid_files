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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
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
    private val moveJournal = SyncMoveJournal(application)
    private var client = store.load()?.let { SyncClient(it) }

    /** Typed or pasted, but not yet answered by Syncthing, so kept in memory only. */
    private var unverified: SyncConfig? = null

    /** Counts the connections that were asked for, to start following the newest one. */
    private val generation = MutableStateFlow(0)

    private val _state = MutableLiveData<SyncState>(
        if (client == null) SyncState.NotSetUp else SyncState.Connecting
    )
    val state: LiveData<SyncState>
        get() = _state

    /** A problem with something that was asked for; null once it has been shown. */
    val error = MutableLiveData<SyncState.Failed?>()

    private val mutex = Mutex()

    val address: String
        get() = client?.config?.address ?: unverified?.address ?: SyncAddresses.DEFAULT

    val isSetUp: Boolean
        get() = client != null

    fun connect(address: String, apiKey: String) {
        // Following the old key would cover up what went wrong with the new one.
        client = null
        unverified = SyncConfig(address, apiKey)
        _state.value = SyncState.Connecting
        generation.value++
    }

    /** Forgets the key and the certificate. */
    fun disconnect() {
        store.clear()
        client = null
        unverified = null
        _state.value = SyncState.NotSetUp
        SyncRequests.update(0)
        generation.value++
    }

    /**
     * Keeps [state] current until cancelled, reconnecting by itself. [onCurrent] is called each
     * time the state has just been confirmed by Syncthing.
     */
    suspend fun monitor(onCurrent: () -> Unit) {
        generation.collectLatest {
            var failures = 0
            while (client != null || unverified != null) {
                try {
                    follow {
                        failures = 0
                        onCurrent()
                    }
                } catch (e: Exception) {
                    val failure = failure(e)
                    _state.value = failure
                    // Trying again would not change the answer.
                    if (failure.kind == SyncException.Kind.BAD_KEY ||
                        failure.kind == SyncException.Kind.CERTIFICATE) {
                        break
                    }
                }
                // Quick at first, as Syncthing takes a few seconds to start.
                delay(if (failures++ < QUICK_RETRIES) QUICK_RETRY_MILLIS else RETRY_MILLIS)
            }
        }
    }

    /** Reads everything, then only what Syncthing's events say has changed. */
    private suspend fun follow(onCurrent: () -> Unit) {
        unverified?.let { verify(it) }
        val client = client ?: return
        finishMove(client)
        // Asked for first, so that nothing that happens while reading is missed.
        var since = withContext(Dispatchers.IO) { client.events(0, 0, 1) }.lastOrNull()?.id ?: 0L
        val startTime = withContext(Dispatchers.IO) { client.startTime() }
        mutex.withLock {
            publish(client, withContext(Dispatchers.IO) { client.overview() })
        }
        onCurrent()
        while (client === this.client) {
            // Not a child of this, so that leaving the tab does not wait for the answer.
            val events = viewModelScope.async(Dispatchers.IO) {
                client.events(since, POLL_SECONDS)
            }.await()
            val restarted = withContext(Dispatchers.IO) { client.startTime() } != startTime
            if (restarted || SyncEvents.hasGap(since, events)) {
                return
            }
            mutex.withLock {
                val overview = (_state.value as? SyncState.Connected)?.overview ?: return
                if (events.isNotEmpty()) {
                    val update = SyncEvents.apply(overview.statuses, events)
                    publish(client, withContext(Dispatchers.IO) {
                        client.overview(overview, update)
                    })
                    since = events.last().id
                }
            }
            onCurrent()
            // Lets a burst of events arrive together.
            delay(BATCH_MILLIS)
        }
    }

    private suspend fun finishMove(client: SyncClient) {
        mutex.withLock {
            try {
                withContext(Dispatchers.IO) { client.finishMove(moveJournal) }
            } catch (e: SyncException) {
                // Something Syncthing refuses must not keep the rest from being shown.
                if (e.kind != SyncException.Kind.FAILED) {
                    throw e
                }
                error.value = failure(e)
            }
        }
    }

    private suspend fun verify(config: SyncConfig) {
        mutex.withLock {
            val candidate = SyncClient(config)
            try {
                withContext(Dispatchers.IO) { candidate.connect() }
            } catch (e: SyncException) {
                // Only a server that is not there yet is worth waiting for.
                if (e.kind != SyncException.Kind.UNREACHABLE && unverified === config) {
                    unverified = null
                }
                throw e
            }
            if (unverified !== config) {
                return
            }
            withContext(Dispatchers.IO) { store.save(candidate.config) }
            if (unverified === config) {
                unverified = null
                client = candidate
            } else if (unverified == null) {
                // Disconnected while it was being saved.
                store.clear()
            }
        }
    }

    private fun publish(client: SyncClient, overview: SyncOverview) {
        if (client === this.client) {
            _state.value = SyncState.Connected(overview)
            SyncRequests.update(overview.pendingDevices.size + overview.pendingFolders.size)
        }
    }

    /** Runs a change and shows its result. */
    fun perform(action: SyncClient.() -> Unit) {
        change(action)
    }

    /** Like [perform], and answers whether it went through. */
    fun change(action: SyncClient.() -> Unit): Deferred<Boolean> {
        val client = client ?: return CompletableDeferred(false)
        return viewModelScope.async {
            mutex.withLock {
                var done = true
                try {
                    withContext(Dispatchers.IO) { client.action() }
                } catch (e: Exception) {
                    error.value = failure(e)
                    done = false
                }
                reload(client)
                done
            }
        }
    }

    private suspend fun reload(client: SyncClient) {
        val overview = (_state.value as? SyncState.Connected)?.overview ?: return
        val update = SyncUpdate(
            overview.statuses, config = true, connections = true, pending = true
        )
        try {
            publish(client, withContext(Dispatchers.IO) { client.overview(overview, update) })
        } catch (e: Exception) {
            val failure = failure(e)
            if (client === this.client) {
                _state.value = failure
            }
        }
    }

    /** Something to show once; null if it could not be read, which [error] then says. */
    suspend fun <T : Any> query(action: SyncClient.() -> T): T? {
        val client = client ?: return null
        return try {
            withContext(Dispatchers.IO) { client.action() }
        } catch (e: Exception) {
            error.value = failure(e)
            null
        }
    }

    /** For what is read over and over: a failure is left to [monitor] to report. */
    suspend fun <T : Any> quietQuery(action: SyncClient.() -> T): T? {
        val client = client ?: return null
        return try {
            withContext(Dispatchers.IO) { client.action() }
        } catch (e: Exception) {
            failure(e)
            null
        }
    }

    fun scanAll() {
        val client = client ?: return
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { client.rescanAll() }
            } catch (e: Exception) {
                val failure = failure(e)
                if (failure.kind != SyncException.Kind.UNREACHABLE) {
                    error.value = failure
                }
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

    private companion object {
        const val POLL_SECONDS = 20
        const val BATCH_MILLIS = 1000L
        const val QUICK_RETRIES = 20
        const val QUICK_RETRY_MILLIS = 1500L
        const val RETRY_MILLIS = 5000L
    }
}
