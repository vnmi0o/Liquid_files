/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.editcopy

import java8.nio.file.FileAlreadyExistsException
import java8.nio.file.LinkOption
import java8.nio.file.Path
import java8.nio.file.StandardOpenOption
import me.zhanghai.android.files.app.application
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.provider.archive.isArchivePath
import me.zhanghai.android.files.provider.common.deleteIfExists
import me.zhanghai.android.files.provider.common.exists
import me.zhanghai.android.files.provider.common.newInputStream
import me.zhanghai.android.files.provider.common.newOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/** Whether an edited copy of the file can be saved beside it. */
val FileItem.canSaveCopyBeside: Boolean
    get() = !attributes.isDirectory && !path.isArchivePath && !path.fileSystem.isReadOnly &&
        path.parent != null

private const val MAX_WORK_AGE_MILLIS = 24 * 60 * 60 * 1000L

/** A folder of its own in the cache; ones that an interrupted run left are removed. */
fun createWorkDirectory(): File {
    val root = File(application.cacheDir, "edit_copy")
    val limit = System.currentTimeMillis() - MAX_WORK_AGE_MILLIS
    root.listFiles()?.filter { it.lastModified() < limit }?.forEach { it.deleteRecursively() }
    return File(root, UUID.randomUUID().toString()).apply { mkdirs() }
}

private fun InputStream.copyCancellablyTo(output: OutputStream, checkCancelled: () -> Unit) {
    val buffer = ByteArray(64 * 1024)
    while (true) {
        checkCancelled()
        val count = read(buffer)
        if (count < 0) {
            break
        }
        output.write(buffer, 0, count)
    }
}

/** The file may be on a server or in a document tree, and decoders want a local one. */
@Throws(IOException::class)
fun Path.copyToLocalFile(file: File, checkCancelled: () -> Unit) {
    newInputStream().use { input ->
        file.outputStream().use { input.copyCancellablyTo(it, checkCancelled) }
    }
}

/**
 * Saves this as a new file in [folder], called [name] or that with a number; an existing file is
 * never touched, and nothing is left behind on failure or cancellation.
 */
@Throws(IOException::class)
fun File.saveAsNewFile(folder: Path, name: String, checkCancelled: () -> Unit): Path {
    for (candidate in EditCopyNames.candidates(name).take(1000)) {
        checkCancelled()
        val path = folder.resolve(candidate)
        if (path.exists(LinkOption.NOFOLLOW_LINKS)) {
            continue
        }
        val output = try {
            path.newOutputStream(StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
        } catch (e: FileAlreadyExistsException) {
            continue
        }
        var isSaved = false
        try {
            output.use { target ->
                inputStream().use { it.copyCancellablyTo(target, checkCancelled) }
            }
            isSaved = true
        } finally {
            if (!isSaved) {
                try {
                    path.deleteIfExists()
                } catch (e: IOException) {
                    e.printStackTrace()
                }
            }
        }
        return path
    }
    throw IOException("No free name for $name")
}
