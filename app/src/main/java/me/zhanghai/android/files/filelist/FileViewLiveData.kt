/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.os.AsyncTask
import android.os.Build
import android.os.CancellationSignal
import android.os.FileObserver
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.RequiresApi
import java8.nio.file.DirectoryIteratorException
import java8.nio.file.Path
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.file.loadFileItem
import me.zhanghai.android.files.home.HiddenPaths
import me.zhanghai.android.files.home.PrivatePaths
import me.zhanghai.android.files.provider.common.newDirectoryStream
import me.zhanghai.android.files.provider.linux.isLinuxPath
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.trash.TrashPaths
import me.zhanghai.android.files.util.CloseableLiveData
import me.zhanghai.android.files.util.Failure
import me.zhanghai.android.files.util.Loading
import me.zhanghai.android.files.util.Stateful
import me.zhanghai.android.files.util.Success
import me.zhanghai.android.files.util.valueCompat
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Future

/**
 * Every file below [root] in one list, without the folders. The first time the files appear while
 * they are still being found; later loads replace the list only once they are complete.
 */
class FileViewLiveData(
    private val root: Path,
    private val sortOptions: () -> FileSortOptions
) : CloseableLiveData<Stateful<List<FileItem>>>() {
    private val handler = Handler(Looper.getMainLooper())
    private val reloadRunnable = Runnable { onReloadDue() }

    private var future: Future<Unit>? = null

    // Canceled along with its walk, which must then post nothing more.
    private var signal = CancellationSignal()

    private var showsHidden = false
    private var loadMillis = 0L
    private var isReloadScheduled = false
    private var isChangedWhileBusy = false

    private val observerLock = Any()
    private var observer: FileObserver? = null
    private var isClosed = false

    init {
        loadValue()
    }

    fun loadValue() {
        cancel()
        val signal = CancellationSignal().also { this.signal = it }
        val previous = value?.value
        value = Loading(previous)
        val showHidden = Settings.FILE_LIST_SHOW_HIDDEN_FILES.valueCompat
        showsHidden = showHidden
        future = (AsyncTask.THREAD_POOL_EXECUTOR as ExecutorService).submit<Unit> {
            val startMillis = SystemClock.elapsedRealtime()
            val files = mutableListOf<FileItem>()
            val value: Stateful<List<FileItem>> = try {
                val folders = walk(files, showHidden, isStreaming = previous == null, signal)
                observe(folders, signal)
                Success(sorted(files))
            } catch (e: Exception) {
                Failure(previous ?: sorted(files).ifEmpty { null }, e)
            }
            val millis = SystemClock.elapsedRealtime() - startMillis
            handler.post {
                if (!signal.isCanceled) {
                    onLoaded(value, millis)
                }
            }
        }
    }

    private fun onLoaded(value: Stateful<List<FileItem>>, millis: Long) {
        loadMillis = millis
        this.value = value
        if (isChangedWhileBusy) {
            isChangedWhileBusy = false
            onChangeObserved()
        }
    }

    /** What is in hidden folders was left out, so filtering the list is not enough. */
    fun onShowHiddenFilesChanged() {
        if (showsHidden != Settings.FILE_LIST_SHOW_HIDDEN_FILES.valueCompat) {
            loadValue()
        }
    }

    /** Returns the folders that were entered. */
    private fun walk(
        files: MutableList<FileItem>,
        showHidden: Boolean,
        isStreaming: Boolean,
        signal: CancellationSignal
    ): List<Path> {
        val rootString = root.toString()
        val folders = mutableListOf(root)
        val schedule = PublishSchedule(SystemClock.elapsedRealtime())
        var index = 0
        while (index < folders.size) {
            val folder = folders[index++]
            try {
                folder.newDirectoryStream().use { stream ->
                    for (path in stream) {
                        if (signal.isCanceled || Thread.interrupted()) {
                            throw InterruptedIOException()
                        }
                        if (!FileViewRules.isShown(path.toString(), rootString, showHidden)) {
                            continue
                        }
                        val file = try {
                            path.loadFileItem()
                        } catch (e: InterruptedIOException) {
                            throw e
                        } catch (e: IOException) {
                            e.printStackTrace()
                            continue
                        }
                        // Linked folders are left out, as they could lead back here.
                        if (file.attributesNoFollowLinks.isDirectory) {
                            folders.add(path)
                        } else if (!file.attributes.isDirectory) {
                            files += file
                            if (files.size >= FileViewRules.MAX_FILES) {
                                return folders
                            }
                        }
                        if (isStreaming &&
                            schedule.isDue(files.size, SystemClock.elapsedRealtime())) {
                            publish(sorted(files), signal)
                        }
                    }
                }
            } catch (e: InterruptedIOException) {
                throw e
            } catch (e: IOException) {
                // One unreadable folder must not hide what the others have.
                if (folder === root) {
                    throw e
                }
                e.printStackTrace()
            } catch (e: DirectoryIteratorException) {
                if (e.cause is InterruptedIOException) {
                    throw e
                }
                e.printStackTrace()
            }
        }
        return folders
    }

    // The adapter sorts as well, which is quick for a list that is in order already.
    private fun sorted(files: List<FileItem>): List<FileItem> =
        files.sortedWith(sortOptions().createComparator())

    private fun publish(files: List<FileItem>, signal: CancellationSignal) {
        handler.post {
            if (!signal.isCanceled) {
                value = Loading(files)
            }
        }
    }

    private fun observe(folders: List<Path>, signal: CancellationSignal) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || !root.isLinuxPath) {
            return
        }
        val files = folders.take(MAX_OBSERVED_FOLDERS).map { it.toFile() }
        val observer = FolderObserver(files) { handler.post { onChangeObserved() } }
        synchronized(observerLock) {
            if (isClosed || signal.isCanceled) {
                return
            }
            this.observer?.stopWatching()
            this.observer = observer
            observer.startWatching()
        }
    }

    private fun onChangeObserved() {
        if (isReloadScheduled || signal.isCanceled) {
            return
        }
        isReloadScheduled = true
        // A copy of many files changes something all the time.
        handler.postDelayed(reloadRunnable, maxOf(MIN_RELOAD_DELAY_MILLIS, loadMillis * 2))
    }

    private fun onReloadDue() {
        isReloadScheduled = false
        if (value is Loading || !hasActiveObservers()) {
            isChangedWhileBusy = true
        } else {
            loadValue()
        }
    }

    override fun onActive() {
        if (isChangedWhileBusy && value !is Loading) {
            isChangedWhileBusy = false
            loadValue()
        }
    }

    private fun cancel() {
        signal.cancel()
        future?.cancel(true)
    }

    override fun close() {
        cancel()
        handler.removeCallbacks(reloadRunnable)
        synchronized(observerLock) {
            isClosed = true
            observer?.stopWatching()
            observer = null
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private class FolderObserver(
        folders: List<File>,
        private val onChange: () -> Unit
    ) : FileObserver(
        folders,
        FileObserver.CREATE or FileObserver.DELETE or FileObserver.MOVED_FROM or
            FileObserver.MOVED_TO or FileObserver.CLOSE_WRITE
    ) {
        override fun onEvent(event: Int, path: String?) {
            if (event and ALL_EVENTS != 0) {
                onChange()
            }
        }
    }

    private companion object {
        const val MAX_OBSERVED_FOLDERS = 1000
        const val MIN_RELOAD_DELAY_MILLIS = 1000L
    }
}

object FileViewRules {
    /** Each file takes about a kilobyte of memory. */
    const val MAX_FILES = 50_000

    private const val NO_MEDIA = ".nomedia"

    /**
     * Whether the file or folder at [path], met on the way down from [root], belongs in the list.
     * Its parents did, so only its own name matters; [root] itself may well be hidden.
     */
    fun isShown(path: String, root: String, showHidden: Boolean): Boolean {
        val name = path.substringAfterLast('/')
        // An empty file that only tells gallery apps to stay out; hundreds of them would be listed.
        return !PrivatePaths.isPrivate(path) && name != TrashPaths.DIRECTORY && name != NO_MEDIA &&
            (showHidden || !name.startsWith('.')) &&
            (!HiddenPaths.isOtherAppStorage(path) || HiddenPaths.isOtherAppStorage(root))
    }
}

/** Shows the first files soon and then ever fewer updates, as each one costs more. */
class PublishSchedule(startMillis: Long) {
    private var lastMillis = startMillis
    private var lastCount = 0

    fun isDue(count: Int, nowMillis: Long): Boolean {
        val interval = if (lastCount == 0) FIRST_MILLIS else INTERVAL_MILLIS
        if (count == 0 || count < lastCount * 2 || nowMillis - lastMillis < interval) {
            return false
        }
        lastMillis = nowMillis
        lastCount = count
        return true
    }

    private companion object {
        const val FIRST_MILLIS = 250L
        const val INTERVAL_MILLIS = 700L
    }
}
