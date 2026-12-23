/*
 * Copyright (c) 2019 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.os.AsyncTask
import android.os.CancellationSignal
import java8.nio.file.Path
import java8.nio.file.Paths
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.file.loadFileItem
import me.zhanghai.android.files.home.PrivatePaths
import me.zhanghai.android.files.provider.common.search
import me.zhanghai.android.files.provider.linux.isLinuxPath
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.trash.TrashPaths
import me.zhanghai.android.files.util.CloseableLiveData
import me.zhanghai.android.files.util.Failure
import me.zhanghai.android.files.util.Loading
import me.zhanghai.android.files.util.Stateful
import me.zhanghai.android.files.util.Success
import me.zhanghai.android.files.util.valueCompat
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Future

class SearchFileListLiveData(
    private val path: Path,
    private val query: String,
    private val movedFolders: List<Path>? = null,
    private val folderOnly: Boolean = false
) : CloseableLiveData<Stateful<List<FileItem>>>() {
    private val foldersOnly = movedFolders != null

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
                val roots = searchRoots()
                val seen = mutableSetOf<Path>()
                for (root in roots) {
                    addIndexedResults(results, root, showHidden, seen, signal)
                }
                for (root in roots) {
                    if (signal.isCanceled) {
                        break
                    }
                    try {
                        walk(root, results, signal)
                    } catch (e: IOException) {
                        // One unreachable place must not hide what the others have.
                        if (roots.size == 1 || e is InterruptedIOException) {
                            throw e
                        }
                        e.printStackTrace()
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

    private fun searchRoots(): List<Path> =
        SearchScope.order(
            if (path.isLinuxPath) path.toString() else null, FileIndexer.mountedVolumes(),
            foldersOnly, folderOnly
        )
            .map { if (it != null) Paths.get(it) else path }
            .filterNot { foldersOnly && it.fileSystem.isReadOnly }

    private fun walk(root: Path, results: SearchResults<FileItem>, signal: CancellationSignal) {
        root.search(query, INTERVAL_MILLIS) { paths: List<Path> ->
            for (path in paths) {
                if (signal.isCanceled) {
                    break
                }
                if (!results.confirm(path)) {
                    loadFileItemOrNull(path)?.let { results.add(it) }
                }
            }
            if (!signal.isCanceled) {
                postValue(Loading(results.snapshot()))
            }
        }
    }

    private fun addIndexedResults(
        results: SearchResults<FileItem>,
        root: Path,
        showHidden: Boolean,
        seen: MutableSet<Path>,
        signal: CancellationSignal
    ) {
        // Our own index has every kind of file; the media index may know newer ones.
        addProvisional(
            results, FileIndexer.search(root, query, showHidden, foldersOnly, signal), seen, signal
        )
        addProvisional(
            results, MediaStoreSearch.search(root, query, foldersOnly, signal), seen, signal
        )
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
                loadFileItemOrNull(path)?.let { results.addProvisional(path, it) }
            }
            if (!signal.isCanceled) {
                postValue(Loading(results.snapshot()))
            }
        }
    }

    private fun loadFileItemOrNull(path: Path): FileItem? {
        // Deleting from the Trash is permanent, so it is never searched.
        if (PrivatePaths.isPrivate(path.toString()) || TrashPaths.isInTrash(path.toString()) ||
            movedFolders?.any { path.startsWith(it) } == true) {
            return null
        }
        return try {
            path.loadFileItem().takeIf { !foldersOnly || it.attributes.isDirectory }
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
