/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import android.database.ContentObserver
import android.os.AsyncTask
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.lifecycle.Observer
import java8.nio.file.Path
import java8.nio.file.Paths
import me.zhanghai.android.files.adaptive.MediaFileRow
import me.zhanghai.android.files.adaptive.MediaFilesQuery
import me.zhanghai.android.files.app.application
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.file.loadFileItem
import me.zhanghai.android.files.filelist.name
import me.zhanghai.android.files.provider.common.NameQuery
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.util.CloseableLiveData
import me.zhanghai.android.files.util.Failure
import me.zhanghai.android.files.util.Loading
import me.zhanghai.android.files.util.Stateful
import me.zhanghai.android.files.util.Success
import me.zhanghai.android.files.util.valueCompat
import java.io.IOException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

/** The files of [category], kept up to date with the media index. For the main thread. */
class CategoryFileListLiveData(
    private val category: FileCategory
) : CloseableLiveData<Stateful<List<FileItem>>>() {
    private val handler = Handler(Looper.getMainLooper())

    // For all files, whatever is searched for.
    private var state: Stateful<List<FileItem>> = Loading(null)

    private var future: Future<Unit>? = null

    // Results of an older load are dropped.
    private var generation = 0
    private var isLoading = false
    private var isOutdated = false
    private var isReloadScheduled = false
    private var showsHiddenFiles = false

    /** Only files with these words in their name are listed; empty lists them all. */
    var query = ""
        set(value) {
            if (field == value) {
                return
            }
            field = value
            publish()
        }

    private val reloadRunnable = Runnable {
        isReloadScheduled = false
        if (isLoading || !hasActiveObservers()) {
            isOutdated = true
        } else {
            load(false)
        }
    }

    private val contentObserver = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) {
            scheduleReload()
        }
    }

    private val hiddenFilesObserver = Observer<Boolean> {
        if (it != showsHiddenFiles) {
            loadValue()
        }
    }

    init {
        loadValue()
        application.contentResolver.registerContentObserver(
            MediaStore.Files.getContentUri("external"), true, contentObserver
        )
        Settings.FILE_LIST_SHOW_HIDDEN_FILES.observeForever(hiddenFilesObserver)
    }

    fun loadValue() {
        state = Loading(state.value)
        publish()
        load(true)
    }

    // Not put off by further changes, or a long copy would keep the list from updating.
    private fun scheduleReload() {
        if (!isReloadScheduled) {
            isReloadScheduled = true
            handler.postDelayed(reloadRunnable, CHANGE_DELAY_MILLIS)
        }
    }

    private fun load(readsAll: Boolean) {
        future?.cancel(true)
        isLoading = true
        isOutdated = false
        showsHiddenFiles = Settings.FILE_LIST_SHOW_HIDDEN_FILES.valueCompat
        val current = ++generation
        val old = state.value.orEmpty()
        future = (AsyncTask.THREAD_POOL_EXECUTOR as ExecutorService).submit<Unit> {
            try {
                var known: Map<String, FileItem> =
                    if (readsAll) emptyMap() else old.associateBy { it.path.toString() }
                if (old.isEmpty() && category.limit > FIRST_PAGE) {
                    // A first screenful straight away.
                    val files = loadFiles(FIRST_PAGE, known)
                    known = files.associateBy { it.path.toString() }
                    handler.post { onLoaded(current, Loading(files)) }
                }
                val files = loadFiles(category.limit, known)
                handler.post { onLoaded(current, Success(files)) }
            } catch (e: Exception) {
                handler.post { onLoaded(current, Failure(state.value, e)) }
            }
        }
    }

    private fun onLoaded(loadGeneration: Int, newState: Stateful<List<FileItem>>) {
        if (loadGeneration != generation) {
            return
        }
        if (newState !is Loading) {
            isLoading = false
            if (isOutdated && hasActiveObservers()) {
                isOutdated = false
                scheduleReload()
            }
        }
        if (newState != state) {
            state = newState
            publish()
        }
    }

    /** Blocking. Files that are in [known] and have not changed since are not read again. */
    private fun loadFiles(limit: Int, known: Map<String, FileItem>): List<FileItem> {
        val selection = category.selection ?: return emptyList()
        return MediaFilesQuery.load(application, selection, category.sortColumn, limit)
            .distinctBy { it.path }
            .mapNotNull { row ->
                if (Thread.interrupted()) {
                    throw InterruptedException()
                }
                known[row.path]?.takeIf { isUnchanged(it, row) }
                    ?: loadFileItemOrNull(Paths.get(row.path))
            }
    }

    private fun isUnchanged(file: FileItem, row: MediaFileRow): Boolean =
        file.attributes.size() == row.sizeBytes &&
            file.attributes.lastModifiedTime().to(TimeUnit.SECONDS) == row.modifiedMillis / 1000

    private fun loadFileItemOrNull(path: Path): FileItem? =
        try {
            path.loadFileItem()
        } catch (e: IOException) {
            // Gone since it was indexed.
            e.printStackTrace()
            null
        }

    private fun publish() {
        val state = state
        val files = state.value?.let { filter(it) }
        value = when (state) {
            is Loading -> Loading(files)
            is Failure -> Failure(files, state.throwable)
            is Success -> Success(files.orEmpty())
        }
    }

    private fun filter(files: List<FileItem>): List<FileItem> {
        val nameQuery = NameQuery(query)
        if (nameQuery.isEmpty) {
            return files
        }
        return files.filter { nameQuery.matches(it.name) }.sortedBy { nameQuery.rank(it.name) }
    }

    override fun onActive() {
        if (isOutdated && !isLoading) {
            load(false)
        }
    }

    override fun close() {
        ++generation
        future?.cancel(true)
        handler.removeCallbacksAndMessages(null)
        application.contentResolver.unregisterContentObserver(contentObserver)
        Settings.FILE_LIST_SHOW_HIDDEN_FILES.removeObserver(hiddenFilesObserver)
    }

    companion object {
        private const val FIRST_PAGE = 120
        private const val CHANGE_DELAY_MILLIS = 700L
    }
}
