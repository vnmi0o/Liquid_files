/*
 * Copyright (c) 2019 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.os.AsyncTask
import android.os.CancellationSignal
import java8.nio.file.Path
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.file.loadFileItem
import me.zhanghai.android.files.home.PrivatePaths
import me.zhanghai.android.files.provider.common.search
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

class SearchFileListLiveData(
    private val path: Path,
    private val query: String
) : CloseableLiveData<Stateful<List<FileItem>>>() {
    private var future: Future<Unit>? = null

    // Canceled along with its search, which must then post nothing more.
    private var signal = CancellationSignal()

    init {
        loadValue()
    }

    fun loadValue() {
        cancel()
        val signal = CancellationSignal().also { this.signal = it }
        value = Loading(emptyList())
        val showHidden = Settings.FILE_LIST_SHOW_HIDDEN_FILES.valueCompat
        future = (AsyncTask.THREAD_POOL_EXECUTOR as ExecutorService).submit<Unit> {
            val results = SearchResults<FileItem>()
            try {
                addIndexedResults(results, showHidden, signal)
                path.search(query, INTERVAL_MILLIS) { paths: List<Path> ->
                    for (path in paths) {
                        if (signal.isCanceled) {
                            break
                        }
                        if (!results.confirm(path.toString())) {
                            loadFileItemOrNull(path)?.let { results.add(it) }
                        }
                    }
                    if (!signal.isCanceled) {
                        postValue(Loading(results.snapshot()))
                    }
                }
                if (!signal.isCanceled) {
                    postValue(Success(results.confirmed()))
                    // After the walk, so that they don't compete for storage.
                    FileIndexer.requestRefresh()
                }
            } catch (e: Exception) {
                if (!signal.isCanceled) {
                    // TODO: Retrieval of previous value is racy.
                    postValue(Failure(valueCompat.value, e))
                }
            }
        }
    }

    private fun addIndexedResults(
        results: SearchResults<FileItem>,
        showHidden: Boolean,
        signal: CancellationSignal
    ) {
        val seen = mutableSetOf<Path>()
        // Our own index has every kind of file; the media index may know newer ones.
        addProvisional(results, FileIndexer.search(path, query, showHidden, signal), seen, signal)
        addProvisional(results, MediaStoreSearch.search(path, query, signal), seen, signal)
    }

    private fun addProvisional(
        results: SearchResults<FileItem>,
        paths: List<Path>,
        seen: MutableSet<Path>,
        signal: CancellationSignal
    ) {
        for (chunk in paths.filter { seen.add(it) }.chunked(INDEXED_BATCH_SIZE)) {
            for (path in chunk) {
                if (signal.isCanceled) {
                    return
                }
                loadFileItemOrNull(path)?.let { results.addProvisional(path.toString(), it) }
            }
            if (!signal.isCanceled) {
                postValue(Loading(results.snapshot()))
            }
        }
    }

    private fun loadFileItemOrNull(path: Path): FileItem? {
        if (PrivatePaths.isPrivate(path.toString())) {
            return null
        }
        return try {
            path.loadFileItem()
        } catch (e: IOException) {
            e.printStackTrace()
            // TODO: Support file without information.
            null
        }
    }

    private fun cancel() {
        signal.cancel()
        future?.cancel(true)
    }

    override fun close() {
        cancel()
    }

    companion object {
        private const val INTERVAL_MILLIS = 500L
        private const val INDEXED_BATCH_SIZE = 50
    }
}
