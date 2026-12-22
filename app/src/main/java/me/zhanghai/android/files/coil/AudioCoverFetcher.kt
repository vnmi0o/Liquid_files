/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.coil

import android.media.MediaMetadataRetriever
import coil.ImageLoader
import coil.decode.DataSource
import coil.decode.ImageSource
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.key.Keyer
import coil.request.Options
import me.zhanghai.android.files.compat.use
import okio.buffer
import okio.source
import java.io.File

/** Coil data for the album art embedded in a local audio file. */
data class AudioCover(val file: File)

class AudioCoverKeyer : Keyer<AudioCover> {
    override fun key(data: AudioCover, options: Options): String =
        "audio_cover:${data.file.path}:${data.file.lastModified()}"
}

class AudioCoverFetcher(private val data: AudioCover, private val options: Options) : Fetcher {
    /** Null, and so a failed request, when the file has no picture. */
    override suspend fun fetch(): FetchResult? {
        val picture = try {
            MediaMetadataRetriever().use { retriever ->
                retriever.setDataSource(data.file.path)
                retriever.embeddedPicture
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        } ?: return null
        return SourceResult(
            ImageSource(picture.inputStream().source().buffer(), options.context), null,
            DataSource.DISK
        )
    }

    class Factory : Fetcher.Factory<AudioCover> {
        override fun create(
            data: AudioCover,
            options: Options,
            imageLoader: ImageLoader
        ): Fetcher = AudioCoverFetcher(data, options)
    }
}
