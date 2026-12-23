/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filetools

import java8.nio.file.FileAlreadyExistsException
import java8.nio.file.LinkOption
import java8.nio.file.Path
import java8.nio.file.StandardOpenOption
import me.zhanghai.android.files.app.application
import me.zhanghai.android.files.provider.common.deleteIfExists
import me.zhanghai.android.files.provider.common.exists
import me.zhanghai.android.files.provider.common.newOutputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlin.math.max

/** Lets long work be cancelled and tell how far it is. */
interface ToolProgress {
    /** Throws a CancellationException once the work is not wanted any more. */
    fun check()

    fun report(done: Int, total: Int)
}

class CancellableInputStream(
    stream: InputStream,
    private val progress: ToolProgress
) : FilterInputStream(stream) {
    override fun read(): Int {
        progress.check()
        return super.read()
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        progress.check()
        return super.read(buffer, offset, length)
    }
}

private class CancellableOutputStream(
    private val stream: OutputStream,
    private val progress: ToolProgress
) : OutputStream() {
    private var isClosed = false

    override fun write(value: Int) {
        progress.check()
        stream.write(value)
    }

    override fun write(buffer: ByteArray, offset: Int, length: Int) {
        progress.check()
        stream.write(buffer, offset, length)
    }

    override fun flush() {
        if (!isClosed) {
            stream.flush()
        }
    }

    override fun close() {
        if (!isClosed) {
            isClosed = true
            stream.close()
        }
    }
}

object ToolOutput {
    private const val BUFFER_SIZE = 64 * 1024

    /**
     * Writes a new file into [folder], called [name] or that with a number; it never touches one
     * that exists, and leaves nothing behind when [block] fails.
     */
    @Throws(IOException::class)
    fun write(
        folder: Path,
        name: String,
        progress: ToolProgress,
        block: (OutputStream) -> Unit
    ): Path {
        for (candidate in ToolNames.candidates(name)) {
            progress.check()
            val path = folder.resolve(candidate)
            if (path.exists(LinkOption.NOFOLLOW_LINKS)) {
                continue
            }
            val stream = try {
                path.newOutputStream(StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
            } catch (e: FileAlreadyExistsException) {
                continue
            }
            var isDone = false
            try {
                BufferedOutputStream(CancellableOutputStream(stream, progress), BUFFER_SIZE)
                    .use(block)
                progress.check()
                isDone = true
            } finally {
                if (!isDone) {
                    try {
                        path.deleteIfExists()
                    } catch (e: IOException) {
                        e.printStackTrace()
                    }
                }
            }
            return path
        }
        throw IOException(name)
    }
}

/** Working files, which the system may clear and which are gone a day after an interruption. */
object ToolCache {
    private const val MAX_AGE_MILLIS = 24 * 60 * 60 * 1000L

    private val root: File
        get() = File(application.cacheDir, "file_tools")

    @Throws(IOException::class)
    fun directory(name: String): File {
        val directory = File(root, name)
        directory.mkdirs()
        if (!directory.isDirectory) {
            throw IOException(directory.path)
        }
        return directory
    }

    fun deleteOld() {
        val limit = System.currentTimeMillis() - MAX_AGE_MILLIS
        root.listFiles()?.forEach { directory ->
            val newest = directory.listFiles()?.maxOfOrNull { it.lastModified() } ?: 0L
            if (max(directory.lastModified(), newest) < limit) {
                directory.deleteRecursively()
            }
        }
    }
}
