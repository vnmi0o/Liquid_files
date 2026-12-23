/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.trash

import android.os.Build
import android.os.Environment
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.widget.Toast
import androidx.annotation.MainThread
import androidx.annotation.PluralsRes
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import java8.nio.file.Path
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.zhanghai.android.files.R
import me.zhanghai.android.files.app.application
import me.zhanghai.android.files.compat.isPrimaryCompat
import me.zhanghai.android.files.compat.pathFileCompat
import me.zhanghai.android.files.compat.stateCompat
import me.zhanghai.android.files.provider.linux.isLinuxPath
import me.zhanghai.android.files.provider.linux.media.MediaScanner
import me.zhanghai.android.files.settings.BooleanSettingLiveData
import me.zhanghai.android.files.settings.SettingLiveData
import me.zhanghai.android.files.storage.StorageVolumeListLiveData
import me.zhanghai.android.files.util.getQuantityString
import me.zhanghai.android.files.util.showToast
import me.zhanghai.android.files.util.valueCompat
import java.io.File
import java.io.IOException

/**
 * Connects the Trash to the app: the setting, the mounted volumes and background work. The work
 * is not tied to a screen, and each item is finished on its own, so it can stop at any point.
 */
object TrashManager {
    // Declared here rather than in Settings.kt so upstream edits to that file never touch it.
    val setting: SettingLiveData<Boolean> =
        BooleanSettingLiveData(R.string.pref_key_trash, R.bool.pref_default_value_trash)

    private val mutableChanges = MutableLiveData(0)

    /** Changes whenever items may have entered or left the Trash. */
    val changes: LiveData<Int>
        get() = mutableChanges

    private val mutableRunning = MutableLiveData(0)

    /** How many operations are running. */
    val running: LiveData<Int>
        get() = mutableRunning

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    val isEnabled: Boolean
        get() = setting.valueCompat

    /** Items trashed before the setting was turned off can still be reached. */
    val isReachable: Boolean
        get() = isEnabled || getVolumes().any { TrashStore.existsOn(it) }

    private fun getVolumes(): List<File> =
        StorageVolumeListLiveData.valueCompat
            .filter {
                it.stateCompat == Environment.MEDIA_MOUNTED &&
                    (it.isPrimaryCompat || Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
            }
            .map { it.pathFileCompat.canonicalOrSelf() }

    fun canTrash(path: Path): Boolean = findTrashable(listOf(path)).isNotEmpty()

    /** Those of [paths] that will go to the Trash; empty while it is turned off. */
    fun findTrashable(paths: Collection<Path>): Set<Path> {
        if (!isEnabled) {
            return emptySet()
        }
        val resolver = Resolver(getVolumes())
        return paths.filterTo(mutableSetOf()) { resolver.resolve(it) != null }
    }

    private fun File.canonicalOrSelf(): File =
        try {
            canonicalFile
        } catch (e: IOException) {
            this
        }

    private class Location(val volume: File, val file: File)

    private class Resolver(private val volumes: List<File>) {
        private val realParents = mutableMapOf<File, File>()

        /** The real location of [path], or null when it can only be deleted normally. */
        fun resolve(path: Path): Location? {
            if (!path.isLinuxPath || !path.isAbsolute) {
                return null
            }
            val file = path.toFile()
            val parent = file.parentFile ?: return null
            // Only the folder is resolved: a link must be moved itself, not what it points to.
            val realFile = File(realParents.getOrPut(parent) { parent.canonicalOrSelf() }, file.name)
            val volume = volumes.filter { realFile.startsWith(it) }
                .maxByOrNull { it.path.length } ?: return null
            val relativePath = realFile.relativeTo(volume).path
            return if (TrashPaths.isTrashable(relativePath)) Location(volume, realFile) else null
        }
    }

    /**
     * An item that cannot be moved stays where it is; it is never deleted instead. [onFinished]
     * runs on the main thread with the items that did move.
     */
    @MainThread
    fun moveToTrash(paths: List<Path>, onFinished: (Set<Path>) -> Unit = {}) {
        val moved = mutableSetOf<Path>()
        launchWork({ onFinished(moved) }) {
            val resolver = Resolver(getVolumes())
            var failed = 0
            for (path in paths) {
                if (generateSequence(path.parent) { it.parent }.any { it in moved }) {
                    // Went along with its folder.
                    continue
                }
                try {
                    val location = resolver.resolve(path)
                        ?: throw IOException("Cannot be moved to Trash: $path")
                    TrashStore(location.volume).trash(location.file, System.currentTimeMillis())
                    moved.add(path)
                    MediaScanner.scan(location.file, true)
                } catch (e: Exception) {
                    e.printStackTrace()
                    ++failed
                }
            }
            report(R.plurals.lf_trash_moved_format, moved.size, false)
            report(R.plurals.lf_trash_move_failed_format, failed, true)
        }
    }

    /** Blocking. The bytes held in the Trash of the mounted volumes. */
    fun size(): Long =
        getVolumes().sumOf { volume ->
            File(volume, TrashPaths.DIRECTORY).listFiles().orEmpty()
                .sumOf { sizeOf(File(it, TrashStore.FILES)) }
        }

    /** A link counts as nothing and is never followed. */
    private fun sizeOf(file: File): Long {
        val stat = try {
            Os.lstat(file.path)
        } catch (e: ErrnoException) {
            return 0L
        }
        return when {
            OsConstants.S_ISDIR(stat.st_mode) -> file.listFiles().orEmpty().sumOf { sizeOf(it) }
            OsConstants.S_ISREG(stat.st_mode) -> stat.st_size
            else -> 0L
        }
    }

    /** Blocking. */
    fun list(): List<TrashEntry> =
        getVolumes().flatMap { TrashStore(it).list() }.sortedByDescending { it.deletedMillis }

    @MainThread
    fun restore(entries: List<TrashEntry>) {
        launchWork {
            var restored = 0
            // Oldest first, so what was deleted first gets its own name back.
            for (entry in entries.sortedBy { it.deletedMillis }) {
                try {
                    val file = TrashStore(entry.volume).restore(entry)
                    ++restored
                    MediaScanner.scan(file)
                    if (entries.size == 1) {
                        reportRestored(file, entry.volume)
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
            if (entries.size > 1) {
                report(R.plurals.lf_trash_restored_format, restored, false)
            }
            report(R.plurals.lf_trash_restore_failed_format, entries.size - restored, true)
        }
    }

    /** Callers must have asked the user first. */
    @MainThread
    fun deletePermanently(entries: List<TrashEntry>) {
        launchWork {
            val failed = entries.count {
                try {
                    !TrashStore(it.volume).delete(it)
                } catch (e: Exception) {
                    e.printStackTrace()
                    true
                }
            }
            report(R.plurals.lf_trash_delete_failed_format, failed, true)
        }
    }

    private fun launchWork(onFinished: () -> Unit = {}, work: () -> Unit) {
        mutableRunning.value = mutableRunning.valueCompat + 1
        scope.launch {
            try {
                withContext(Dispatchers.IO) { work() }
                onFinished()
            } finally {
                mutableRunning.value = mutableRunning.valueCompat - 1
                mutableChanges.value = mutableChanges.valueCompat + 1
            }
        }
    }

    /** Names the place, because it is not always the one the item came from. */
    private fun reportRestored(file: File, volume: File) {
        val folder = file.parentFile
        val folderName = if (folder == null || folder == volume) {
            application.getString(R.string.lf_trash_top_folder)
        } else {
            folder.name
        }
        application.showToast(
            application.getString(R.string.lf_trash_restored_single_format, file.name, folderName)
        )
    }

    private fun report(@PluralsRes messageRes: Int, count: Int, isError: Boolean) {
        if (count > 0) {
            application.showToast(
                application.getQuantityString(messageRes, count, count),
                if (isError) Toast.LENGTH_LONG else Toast.LENGTH_SHORT
            )
        }
    }
}
