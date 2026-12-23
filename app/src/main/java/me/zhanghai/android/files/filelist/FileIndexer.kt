/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.Manifest
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Build
import android.os.CancellationSignal
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.provider.MediaStore
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import java8.nio.file.Path
import me.zhanghai.android.files.app.application
import me.zhanghai.android.files.app.powerManager
import me.zhanghai.android.files.app.storageManager
import me.zhanghai.android.files.compat.checkSelfPermissionCompat
import me.zhanghai.android.files.compat.directoryCompat
import me.zhanghai.android.files.compat.stateCompat
import me.zhanghai.android.files.compat.storageVolumesCompat
import me.zhanghai.android.files.provider.linux.LinuxSearch
import me.zhanghai.android.files.provider.linux.isLinuxPath
import me.zhanghai.android.files.storage.StorageVolumeListLiveData
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.lang.ref.SoftReference
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Keeps a [FileNameIndex] per mounted volume up to date while the app is visible. It only gives a
 * search its first answer; the walk stays the authority.
 */
object FileIndexer {
    private const val MAX_RESULTS = 500
    private const val START_DELAY_MILLIS = 5_000L
    private const val CHANGE_DELAY_MILLIS = 30_000L
    private const val DIRECTORY_NAME = "search-index"
    private const val EXTENSION = ".idx"

    private val handler by lazy { Handler(Looper.getMainLooper()) }

    private val executor by lazy {
        Executors.newSingleThreadExecutor { runnable ->
            Thread({
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
                runnable.run()
            }, "FileIndexer")
        }
    }

    // Outside of backups and device transfers by definition.
    private val directory: File
        get() = File(application.noBackupFilesDir, DIRECTORY_NAME)

    private val cache = ConcurrentHashMap<String, Pair<Long, SoftReference<FileNameIndex>>>()

    @Volatile
    private var changedAtMillis = 0L

    @Volatile
    private var volumeGeneration = 0

    // Walking all storage is for while the app is on screen.
    @Volatile
    private var isAppVisible = false

    // Main thread only.
    private var scheduledAtMillis = Long.MAX_VALUE

    private val refreshRunnable = Runnable {
        scheduledAtMillis = Long.MAX_VALUE
        executor.execute { refresh() }
    }

    /** Costs nothing now; work begins some time after the first screen is up. */
    fun initialize() {
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            private var isStartScheduled = false

            override fun onStart(owner: LifecycleOwner) {
                isAppVisible = true
                if (!isStartScheduled) {
                    isStartScheduled = true
                    handler.postDelayed({ start() }, START_DELAY_MILLIS)
                } else {
                    // Whatever became due while in the background.
                    requestRefresh(START_DELAY_MILLIS)
                }
            }

            override fun onStop(owner: LifecycleOwner) {
                isAppVisible = false
            }
        })
    }

    private fun start() {
        // Other apps' changes and ours reach the media database, renames and deletes included.
        application.contentResolver.registerContentObserver(
            MediaStore.Files.getContentUri("external"), true,
            object : ContentObserver(handler) {
                override fun onChange(selfChange: Boolean) {
                    changedAtMillis = System.currentTimeMillis()
                    requestRefresh(CHANGE_DELAY_MILLIS)
                }
            }
        )
        // Also called right away, which does the first refresh.
        StorageVolumeListLiveData.observeForever {
            ++volumeGeneration
            requestRefresh()
        }
    }

    /** Rebuilds whatever is due. Safe to call often and from any thread. */
    fun requestRefresh(delayMillis: Long = 0) {
        handler.post {
            val atMillis = SystemClock.uptimeMillis() + delayMillis
            if (atMillis < scheduledAtMillis) {
                scheduledAtMillis = atMillis
                handler.removeCallbacks(refreshRunnable)
                handler.postAtTime(refreshRunnable, atMillis)
            }
        }
    }

    /** Blocking. Empty when [directory] isn't in an indexed volume. The paths may be stale. */
    fun search(
        directory: Path,
        query: String,
        showHidden: Boolean,
        foldersOnly: Boolean,
        signal: CancellationSignal
    ): List<Path> {
        val directoryString = directory.toString()
        if (!directory.isLinuxPath || !directoryString.startsWith("/storage/")) {
            return emptyList()
        }
        val prefix = directoryString.trimEnd('/') + "/"
        return try {
            load(directoryString)
                ?.search(directoryString, query, showHidden, MAX_RESULTS, foldersOnly) {
                    signal.isCanceled
                }
                .orEmpty()
                .map { directory.resolve(it.substring(prefix.length)) }
        } catch (e: Exception) {
            // The walk must run whatever happens here.
            e.printStackTrace()
            emptyList()
        } catch (e: OutOfMemoryError) {
            e.printStackTrace()
            emptyList()
        }
    }

    /** The index of the volume holding [path], if there is a sound one. */
    private fun load(path: String): FileNameIndex? {
        val file = this.directory.listFiles()?.find {
            it.name.endsWith(EXTENSION) && isWithin(path, rootOf(it))
        } ?: return null
        // Keyed by the file's time too, so that a rebuild racing with this read can't stick.
        val lastModified = file.lastModified()
        cache[file.name]?.takeIf { it.first == lastModified }?.second?.get()?.let { return it }
        val index = try {
            FileNameIndex.decode(file.readBytes())
        } catch (e: IOException) {
            e.printStackTrace()
            return null
        }
        if (index == null) {
            // Damaged or outdated; the next refresh writes a new one.
            file.delete()
            return null
        }
        cache[file.name] = lastModified to SoftReference(index)
        return index
    }

    private fun isWithin(path: String, root: String): Boolean =
        path == root || path.startsWith("$root/")

    // Volume roots contain no '%', so this can be undone.
    private fun fileNameOf(root: String): String = root.replace('/', '%') + EXTENSION

    private fun rootOf(file: File): String = file.name.removeSuffix(EXTENSION).replace('%', '/')

    fun mountedVolumes(): List<String> =
        storageManager.storageVolumesCompat
            .filter {
                it.stateCompat == Environment.MEDIA_MOUNTED ||
                    it.stateCompat == Environment.MEDIA_MOUNTED_READ_ONLY
            }
            .mapNotNull { it.directoryCompat?.path }

    private fun refresh() {
        // Whatever asks next, a change or a search, tries again.
        if (!isAppVisible || powerManager.isPowerSaveMode || !hasStorageAccess()) {
            return
        }
        try {
            val generation = volumeGeneration
            val roots = mountedVolumes()
            val names = roots.map { fileNameOf(it) }.toSet()
            // Unmounted volumes and leftovers of an interrupted write.
            directory.listFiles()?.filter { it.name !in names }?.forEach {
                it.delete()
                cache.remove(it.name)
            }
            var nextDelayMillis: Long? = null
            for (root in roots) {
                val delayMillis = FileNameIndex.refreshDelayMillis(
                    readBuiltAt(File(directory, fileNameOf(root))), changedAtMillis,
                    System.currentTimeMillis()
                ) ?: continue
                if (delayMillis > 0) {
                    nextDelayMillis = minOf(delayMillis, nextDelayMillis ?: delayMillis)
                } else {
                    // Stays canceled: the app coming back mid-walk must not leave gaps.
                    var isCanceled = false
                    rebuild(root) {
                        isCanceled = isCanceled || volumeGeneration != generation || !isAppVisible
                        isCanceled
                    }
                }
            }
            nextDelayMillis?.let { requestRefresh(it) }
        } catch (e: Exception) {
            // An index is never worth a crash.
            e.printStackTrace()
        } catch (e: OutOfMemoryError) {
            e.printStackTrace()
        }
    }

    private fun rebuild(root: String, isCanceled: () -> Boolean) {
        // Stamped with the start, so that changes made during the walk count as newer.
        val index = FileNameIndex.build(
            root, System.currentTimeMillis(), { LinuxSearch.listNames(it) }, isCanceled
        ) ?: return
        // A volume that went away during the walk would leave a partial index.
        if (LinuxSearch.listNames(root) == null) {
            return
        }
        val name = fileNameOf(root)
        directory.mkdirs()
        val temporaryFile = File(directory, "$name.tmp")
        try {
            temporaryFile.writeBytes(index.encode())
            if (!temporaryFile.renameTo(File(directory, name))) {
                temporaryFile.delete()
            }
        } catch (e: IOException) {
            // Most likely out of space.
            e.printStackTrace()
            temporaryFile.delete()
        }
        cache.remove(name)
    }

    private fun readBuiltAt(file: File): Long? =
        try {
            DataInputStream(file.inputStream().buffered()).use { FileNameIndex.decodeBuiltAt(it) }
        } catch (e: IOException) {
            null
        }

    private fun hasStorageAccess(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            application.checkSelfPermissionCompat(Manifest.permission.READ_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }
}
