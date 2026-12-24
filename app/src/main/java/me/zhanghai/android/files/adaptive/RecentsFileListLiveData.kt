/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import android.database.ContentObserver
import android.os.AsyncTask
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.Observer
import androidx.preference.PreferenceManager
import java8.nio.file.Paths
import me.zhanghai.android.files.R
import me.zhanghai.android.files.app.application
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.file.loadFileItem
import me.zhanghai.android.files.filejob.FileJobProgressStore
import me.zhanghai.android.files.filelist.FileSortOptions
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.trash.TrashManager
import me.zhanghai.android.files.util.CloseableLiveData
import me.zhanghai.android.files.util.Failure
import me.zhanghai.android.files.util.Loading
import me.zhanghai.android.files.util.Stateful
import me.zhanghai.android.files.util.Success
import me.zhanghai.android.files.util.valueCompat
import java.io.File
import java.io.IOException
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future

/**
 * The recent files and folders for the Files list. Everything that any of the screen's choices can
 * show is loaded at once, so switching between them only filters. For the main thread.
 */
class RecentsFileListLiveData : CloseableLiveData<Stateful<List<FileItem>>>(Loading(null)) {
    private class Contents(
        val data: RecentsData,
        /** By path; what is gone from the storage is missing. */
        val items: Map<String, FileItem>,
        /** False while only what is shown first has been read. */
        val isComplete: Boolean
    )

    private val handler = Handler(Looper.getMainLooper())

    private var mode = loadMode()
    private var wantedSource: String? = null

    private var contents: Contents? = null
    private var places = emptyMap<String, Int>()

    private val _state = MutableLiveData(RecentsState(mode))
    val state: LiveData<RecentsState> get() = _state

    private var future: Future<*>? = null

    // Results of an older load are dropped.
    private var generation = 0
    private var isLoading = false
    private var isRefreshing = false
    private var isOutdated = false
    private var isReloadScheduled = false

    private val appLabels = HashMap<String, String?>()

    /**
     * Set while files are selected: rows must not move under the finger, nor selected ones leave
     * the list. Changes wait until this is over, unless the user asks for them.
     */
    var isHeld = false
        set(value) {
            field = value
            if (!value && isOutdated) {
                reload()
            }
        }

    private val reloadRunnable = Runnable {
        isReloadScheduled = false
        reload()
    }

    private val contentObserver = object : ContentObserver(handler) {
        // Not put off by further changes, or a long copy would keep the list from updating.
        override fun onChange(selfChange: Boolean) {
            if (!isReloadScheduled) {
                isReloadScheduled = true
                handler.postDelayed(reloadRunnable, CHANGE_DELAY_MILLIS)
            }
        }
    }

    // A folder can be deleted or renamed without a change to the media index.
    private val changeObserver = Observer<Int> { reload() }

    private val hiddenFilesObserver = Observer<Boolean> {
        if (hasActiveObservers()) {
            loadValue()
        }
    }

    init {
        application.contentResolver.registerContentObserver(
            MediaStore.Files.getContentUri("external"), true, contentObserver
        )
        FileJobProgressStore.finishedJobs.observeForever(changeObserver)
        TrashManager.changes.observeForever(changeObserver)
        Settings.FILE_LIST_SHOW_HIDDEN_FILES.observeForever(hiddenFilesObserver)
    }

    fun setMode(mode: RecentsMode) {
        if (this.mode == mode) {
            return
        }
        this.mode = mode
        PreferenceManager.getDefaultSharedPreferences(application).edit()
            .putString(KEY_MODE, mode.name).apply()
        publish()
    }

    /** Null shows the files of every app. */
    fun setSource(key: String?) {
        if (wantedSource == key) {
            return
        }
        wantedSource = key
        publish()
    }

    /** The history's own order takes the place of sorting by date. */
    fun createComparator(options: FileSortOptions): Comparator<FileItem> =
        if (options.by == FileSortOptions.By.LAST_MODIFIED) {
            RecentsOrder.comparator<FileItem>(
                places, options.order == FileSortOptions.Order.DESCENDING
            ) { it.path.toString() }
        } else {
            options.createComparator()
        }

    /** For when the user asks; other changes come by themselves. */
    fun loadValue() {
        isRefreshing = true
        publish()
        load()
    }

    /** Also when becoming active, so there is nothing to do before that. */
    private fun reload() {
        if (!hasActiveObservers()) {
            return
        }
        if (isLoading) {
            isOutdated = true
        } else {
            load()
        }
    }

    override fun onActive() {
        reload()
    }

    private fun load() {
        future?.cancel(true)
        isLoading = true
        isOutdated = false
        val current = ++generation
        val isFirst = contents == null
        val mode = mode
        val source = wantedSource
        future = (AsyncTask.THREAD_POOL_EXECUTOR as ExecutorService).submit<Unit> {
            try {
                val data = loadData()
                var items = emptyMap<String, FileItem>()
                if (isFirst) {
                    // What is shown comes first; the other choices follow.
                    items = loadItems(RecentsContent.state(data, mode, source).entries, items)
                    val firstContents = Contents(data, items, false)
                    handler.post { onLoaded(current, firstContents) }
                }
                items = loadItems(data.files + data.folders, items)
                val allContents = Contents(data, items, true)
                handler.post { onLoaded(current, allContents) }
            } catch (e: Exception) {
                handler.post { onFailed(current, e) }
            }
        }
    }

    private fun onLoaded(loadGeneration: Int, newContents: Contents) {
        if (loadGeneration != generation) {
            return
        }
        val isDropped = isHeld && !isRefreshing &&
            shownPaths(newContents) != contents?.let { shownPaths(it) }
        if (!isDropped) {
            contents = newContents
        }
        if (newContents.isComplete) {
            isLoading = false
            isRefreshing = false
        }
        if (!isDropped) {
            publish()
        }
        if (newContents.isComplete) {
            if (isDropped) {
                isOutdated = true
            } else if (isOutdated) {
                reload()
            }
        }
    }

    private fun onFailed(loadGeneration: Int, exception: Exception) {
        if (loadGeneration != generation) {
            return
        }
        isLoading = false
        isRefreshing = false
        value = Failure(value?.value, exception)
    }

    private fun shownPaths(contents: Contents): List<String> =
        RecentsContent.state(contents.data, mode, wantedSource).entries.map { it.path }
            .filter { it in contents.items }

    private fun publish() {
        val contents = contents
        if (contents == null) {
            _state.value = RecentsState(mode)
            value = Loading(null)
            return
        }
        val state = RecentsContent.state(contents.data, mode, wantedSource)
        places = state.entries.withIndex().associate { (index, entry) -> entry.path to index }
        _state.value = state
        val files = state.entries.mapNotNull { contents.items[it.path] }
        value = if (contents.isComplete && !isRefreshing) Success(files) else Loading(files)
    }

    /** Blocking. */
    private fun loadItems(
        entries: List<RecentEntry>,
        known: Map<String, FileItem>
    ): Map<String, FileItem> {
        val items = HashMap(known)
        for (entry in entries) {
            if (entry.path in items) {
                continue
            }
            try {
                items[entry.path] = Paths.get(entry.path).loadFileItem()
            } catch (e: IOException) {
                // Gone since it was indexed.
                e.printStackTrace()
            }
        }
        return items
    }

    /** Blocking. */
    private fun loadData(): RecentsData {
        val showHidden = Settings.FILE_LIST_SHOW_HIDDEN_FILES.valueCompat
        // Listing a big folder takes a good while, so several are listed at once, and while the
        // files are looked up.
        val visited = VisitedFolders.entries()
        val listings = visited.filter { it.isDirectory }.associate { entry ->
            entry.path to listingExecutor.submit(Callable { File(entry.path).list() })
        }
        // More than are shown, so that one app's files do not thin out to a few.
        val files = RecentFilesQuery.load(application, SOURCE_POOL, withSource = true)
        @Suppress("DEPRECATION")
        val storageRoot = Environment.getExternalStorageDirectory().path
        val folders = RecentFolderFilter.filter(visited, storageRoot, showHidden) {
            listings[it]?.get()
        }
        return RecentsData(files, folders, RecentsContent.choices(files, ::sourceLabel))
    }

    @Synchronized
    private fun sourceLabel(key: String): String? =
        when (key) {
            RecentOwners.SCREENSHOTS ->
                application.getString(R.string.lf_recents_source_screenshots)
            RecentOwners.SAVED -> application.getString(R.string.lf_recents_source_saved)
            RecentOwners.DOWNLOADS -> application.getString(R.string.lf_recents_source_downloads)
            else -> appLabels.getOrPut(key) {
                runCatching {
                    val packageManager = application.packageManager
                    packageManager.getApplicationLabel(packageManager.getApplicationInfo(key, 0))
                        .toString()
                }.getOrNull()
            }
        }

    override fun close() {
        ++generation
        future?.cancel(true)
        handler.removeCallbacksAndMessages(null)
        application.contentResolver.unregisterContentObserver(contentObserver)
        FileJobProgressStore.finishedJobs.removeObserver(changeObserver)
        TrashManager.changes.removeObserver(changeObserver)
        Settings.FILE_LIST_SHOW_HIDDEN_FILES.removeObserver(hiddenFilesObserver)
    }

    companion object {
        private const val KEY_MODE = "lf_recents_mode"
        private const val SOURCE_POOL = 300
        private const val CHANGE_DELAY_MILLIS = 700L
        private const val LISTING_THREADS = 8

        // Its own threads: the load that waits for these runs on the shared ones.
        private val listingExecutor by lazy { Executors.newFixedThreadPool(LISTING_THREADS) }

        private fun loadMode(): RecentsMode =
            PreferenceManager.getDefaultSharedPreferences(application)
                .getString(KEY_MODE, null)
                ?.let { name -> RecentsMode.values().firstOrNull { it.name == name } }
                ?: RecentsMode.ALL
    }
}
