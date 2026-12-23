/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.coil

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.util.LruCache
import androidx.core.graphics.drawable.toDrawable
import coil.ImageLoader
import coil.annotation.ExperimentalCoilApi
import coil.decode.DataSource
import coil.disk.DiskCache
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.SourceResult
import coil.request.Options
import java8.nio.file.Path
import java8.nio.file.attribute.BasicFileAttributes
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import me.zhanghai.android.files.app.application
import me.zhanghai.android.files.file.lastModifiedInstant
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException

/**
 * Small pictures of local files, kept in the app's own cache folder, because making one again means
 * decoding a whole photo or opening a video. Also knows which files turned out to have none.
 */
@OptIn(ExperimentalCoilApi::class)
object ThumbnailCache {
    private const val MAX_BYTES = 256L * 1024 * 1024
    private const val QUALITY = 85

    private const val NO_PICTURE = 0
    private const val SAMPLED = 1
    private const val FULL_SIZE = 2

    private class Entry(val bitmap: Bitmap?, val isSampled: Boolean)

    private val diskCache by lazy {
        DiskCache.Builder()
            .directory(File(application.cacheDir, "lf_thumbnails"))
            .maxSizeBytes(MAX_BYTES)
            .build()
    }

    // Media files are otherwise opened by as many threads as there are tiles on the screen.
    private val generating =
        Semaphore((Runtime.getRuntime().availableProcessors() - 2).coerceIn(2, 6))

    // A fling would otherwise decode as many stored pictures at once as there are IO threads.
    private val reading =
        Semaphore((Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 4))

    // A tile often asks again while its picture is still being made; it then waits for that one.
    private val locks = Array(64) { Mutex() }

    private val withoutPicture = LruCache<String, Boolean>(8192)

    /** Whether [path] was opened before and has no picture, so that asking again is pointless. */
    fun hasNoPicture(path: Path, attributes: BasicFileAttributes): Boolean =
        withoutPicture.get(fileKey(path, attributes)) != null

    /**
     * The thumbnail for [options], from [fetch] if it is not stored yet; [isWithoutPicture] says
     * after a fetch without a result whether that is final.
     */
    suspend fun load(
        path: Path,
        attributes: BasicFileAttributes,
        options: Options,
        imageLoader: ImageLoader,
        fetch: suspend () -> FetchResult?,
        isWithoutPicture: () -> Boolean
    ): FetchResult? {
        val fileKey = fileKey(path, attributes)
        // The number is raised when stored pictures have to be made again.
        val key = "$fileKey:${attributes.size()}:${options.size}:${options.scale}:2"
        read(key, path, attributes, options)?.let { return it.toResult(options) }
        val lock = locks[(key.hashCode() and Int.MAX_VALUE) % locks.size]
        return lock.withLock {
            val stored = read(key, path, attributes, options)
            if (stored != null) {
                stored.toResult(options)
            } else {
                generating.withPermit {
                    // Once begun it is finished and stored, even if the tile has scrolled away.
                    withContext(NonCancellable) {
                        val result = decode(fetch(), options, imageLoader)
                        if (result != null) {
                            val kind = if (result.isSampled) SAMPLED else FULL_SIZE
                            // Moving pictures are not stored.
                            (result.drawable as? BitmapDrawable)
                                ?.let { write(key, path, attributes, kind, it.bitmap) }
                        } else if (isWithoutPicture()) {
                            withoutPicture.put(fileKey, true)
                            write(key, path, attributes, NO_PICTURE, null)
                        }
                        result
                    }
                }
            }
        }
    }

    private fun fileKey(path: Path, attributes: BasicFileAttributes): String =
        "$path:${attributes.lastModifiedInstant.toEpochMilli()}"

    private fun Entry.toResult(options: Options): FetchResult? =
        bitmap?.let {
            DrawableResult(it.toDrawable(options.context.resources), isSampled, DataSource.DISK)
        }

    private suspend fun decode(
        result: FetchResult?,
        options: Options,
        imageLoader: ImageLoader
    ): DrawableResult? {
        if (result !is SourceResult) {
            return result as DrawableResult?
        }
        return result.source.use {
            var index = 0
            while (true) {
                val (decoder, decoderIndex) =
                    imageLoader.components.newDecoder(result, options, imageLoader, index) ?: break
                val decoded = decoder.decode()
                if (decoded != null) {
                    return@use DrawableResult(
                        decoded.drawable, decoded.isSampled, result.dataSource
                    )
                }
                index = decoderIndex + 1
            }
            null
        }
    }

    private suspend fun read(
        key: String,
        path: Path,
        attributes: BasicFileAttributes,
        options: Options
    ): Entry? = reading.withPermit { readNow(key, path, attributes, options) }

    private fun readNow(
        key: String,
        path: Path,
        attributes: BasicFileAttributes,
        options: Options
    ): Entry? =
        try {
            diskCache.openSnapshot(key)?.use { snapshot ->
                val (kind, duration) =
                    DataInputStream(snapshot.metadata.toFile().inputStream()).use {
                        it.readInt() to it.readLong()
                    }
                if (duration >= 0) {
                    MediaDurations.put(path, attributes, duration)
                }
                if (kind == NO_PICTURE) {
                    withoutPicture.put(fileKey(path, attributes), true)
                    Entry(null, false)
                } else {
                    val bitmapOptions = BitmapFactory.Options().apply {
                        inPreferredConfig = options.config.toSoftware()
                    }
                    BitmapFactory.decodeFile(snapshot.data.toFile().path, bitmapOptions)
                        ?.let { Entry(it, kind == SAMPLED) }
                }
            }
        } catch (e: IOException) {
            e.printStackTrace()
            null
        }

    private fun write(
        key: String,
        path: Path,
        attributes: BasicFileAttributes,
        kind: Int,
        bitmap: Bitmap?
    ) {
        try {
            val editor = diskCache.openEditor(key) ?: return
            try {
                DataOutputStream(editor.metadata.toFile().outputStream()).use {
                    it.writeInt(kind)
                    it.writeLong(MediaDurations.get(path, attributes) ?: -1)
                }
                editor.data.toFile().outputStream().buffered().use {
                    if (bitmap != null && !bitmap.compress(formatFor(bitmap), QUALITY, it)) {
                        throw IOException("Cannot store the thumbnail of $path")
                    }
                }
                editor.commit()
            } catch (e: Exception) {
                editor.abort()
                throw e
            }
        } catch (e: Exception) {
            // Such as a full disk; the thumbnail itself is fine.
            e.printStackTrace()
        }
    }

    @Suppress("DEPRECATION")
    private fun formatFor(bitmap: Bitmap): Bitmap.CompressFormat =
        when {
            !bitmap.hasAlpha() -> Bitmap.CompressFormat.JPEG
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> Bitmap.CompressFormat.WEBP_LOSSY
            else -> Bitmap.CompressFormat.WEBP
        }
}
