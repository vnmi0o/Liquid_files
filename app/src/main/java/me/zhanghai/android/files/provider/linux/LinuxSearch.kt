/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.provider.linux

import android.os.SystemClock
import android.system.OsConstants
import java8.nio.file.DirectoryIteratorException
import java8.nio.file.LinkOption
import java8.nio.file.Path
import java8.nio.file.attribute.BasicFileAttributes
import me.zhanghai.android.files.filelist.FileNameIndex
import me.zhanghai.android.files.provider.common.PrioritizedSearch
import me.zhanghai.android.files.provider.common.PrioritizedSearch.Entry
import me.zhanghai.android.files.provider.common.PrioritizedSearch.Kind
import me.zhanghai.android.files.provider.common.SearchBatcher
import me.zhanghai.android.files.provider.common.newDirectoryStream
import me.zhanghai.android.files.provider.common.readAttributes
import me.zhanghai.android.files.provider.common.toByteString
import me.zhanghai.android.files.provider.linux.syscall.Syscall
import me.zhanghai.android.files.provider.linux.syscall.SyscallException
import me.zhanghai.android.files.provider.root.isRunningAsRoot
import java.io.IOException

/**
 * Local search that reads names and entry types from readdir(), so that files which don't match
 * cost no further system call.
 */
internal object LinuxSearch {
    private const val MAX_BATCH_SIZE = 200

    // d_type values from <dirent.h>.
    private const val DT_UNKNOWN = 0
    private const val DT_DIR = 4
    private const val DT_LNK = 10

    private val BYTE_STRING_DOT = ".".toByteString()
    private val BYTE_STRING_DOT_DOT = "..".toByteString()

    @Throws(IOException::class)
    fun search(
        directory: LinuxPath,
        query: String,
        intervalMillis: Long,
        listener: (List<Path>) -> Unit
    ) {
        PrioritizedSearch.search<Path>(
            directory, query, { it.toString() }, { list(it as LinuxPath) }, { identity(it) },
            SearchBatcher(
                intervalMillis, MAX_BATCH_SIZE, { SystemClock.elapsedRealtime() }, listener
            )
        )
    }

    /**
     * The entries of a folder for the name index, or null when it can't be opened. Links are never
     * reported as directories, so that the index doesn't follow them.
     */
    fun listNames(directory: String): List<FileNameIndex.Child>? {
        val children = mutableListOf<FileNameIndex.Child>()
        try {
            val dir = Syscall.opendir(directory.toByteString())
            try {
                while (true) {
                    val dirent = Syscall.readdir(dir) ?: break
                    val name = dirent.d_name
                    if (name == BYTE_STRING_DOT || name == BYTE_STRING_DOT_DOT) {
                        continue
                    }
                    val nameString = name.toString()
                    val isDirectory = when (dirent.d_type) {
                        DT_DIR -> true
                        DT_UNKNOWN -> isDirectoryNoFollow("$directory/$nameString")
                        else -> false
                    }
                    children += FileNameIndex.Child(nameString, isDirectory)
                }
            } finally {
                Syscall.closedir(dir)
            }
        } catch (e: SyscallException) {
            e.printStackTrace()
            return null
        }
        return children
    }

    private fun isDirectoryNoFollow(path: String): Boolean =
        try {
            OsConstants.S_ISDIR(Syscall.lstat(path.toByteString()).st_mode)
        } catch (e: SyscallException) {
            false
        }

    private fun list(directory: LinuxPath): List<Entry<Path>> =
        // Folders that need root go through the rootable provider, as for any other listing.
        if (!isRunningAsRoot && directory.isRootRequired(false)) {
            listWithProvider(directory)
        } else {
            listWithSyscalls(directory)
        }

    private fun listWithSyscalls(directory: LinuxPath): List<Entry<Path>> {
        val entries = mutableListOf<Entry<Path>>()
        try {
            val dir = Syscall.opendir(directory.toByteString())
            try {
                while (!Thread.currentThread().isInterrupted) {
                    val dirent = Syscall.readdir(dir) ?: break
                    val name = dirent.d_name
                    if (name == BYTE_STRING_DOT || name == BYTE_STRING_DOT_DOT) {
                        continue
                    }
                    val kind = when (dirent.d_type) {
                        DT_DIR -> Kind.DIRECTORY
                        DT_LNK, DT_UNKNOWN -> statKind(directory.resolve(name))
                        else -> Kind.FILE
                    }
                    entries += Entry<Path>(name.toString(), kind) { directory.resolve(name) }
                }
            } finally {
                Syscall.closedir(dir)
            }
        } catch (e: SyscallException) {
            // We are searching and ignoring errors, so just print it.
            e.printStackTrace()
        }
        return entries
    }

    private fun statKind(path: LinuxPath): Kind =
        try {
            val bytes = path.toByteString()
            val mode = Syscall.lstat(bytes).st_mode
            when {
                OsConstants.S_ISDIR(mode) -> Kind.DIRECTORY
                OsConstants.S_ISLNK(mode) && OsConstants.S_ISDIR(Syscall.stat(bytes).st_mode) ->
                    Kind.DIRECTORY_LINK
                else -> Kind.FILE
            }
        } catch (e: SyscallException) {
            Kind.FILE
        }

    private fun listWithProvider(directory: LinuxPath): List<Entry<Path>> {
        val entries = mutableListOf<Entry<Path>>()
        try {
            directory.newDirectoryStream().use { stream ->
                for (path in stream) {
                    if (Thread.currentThread().isInterrupted) {
                        break
                    }
                    val name = path.fileName?.toString() ?: continue
                    entries += Entry<Path>(name, providerKind(path)) { path }
                }
            }
        } catch (e: IOException) {
            e.printStackTrace()
        } catch (e: DirectoryIteratorException) {
            e.printStackTrace()
        }
        return entries
    }

    private fun providerKind(path: Path): Kind =
        try {
            val attributes =
                path.readAttributes(BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
            when {
                attributes.isDirectory -> Kind.DIRECTORY
                attributes.isSymbolicLink &&
                    path.readAttributes(BasicFileAttributes::class.java).isDirectory ->
                    Kind.DIRECTORY_LINK
                else -> Kind.FILE
            }
        } catch (e: IOException) {
            Kind.FILE
        }

    private fun identity(directory: Path): Any? =
        try {
            directory.readAttributes(BasicFileAttributes::class.java).fileKey()
        } catch (e: IOException) {
            null
        }
}
