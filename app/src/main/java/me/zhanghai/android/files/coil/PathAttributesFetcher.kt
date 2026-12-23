/*
 * Copyright (c) 2020 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.coil

import android.content.Context
import android.content.pm.ApplicationInfo
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.graphics.drawable.toDrawable
import coil.ImageLoader
import coil.decode.ImageSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.key.Keyer
import coil.request.ImageRequest
import coil.request.Options
import coil.size.Dimension
import java8.nio.file.Path
import java8.nio.file.attribute.BasicFileAttributes
import me.zhanghai.android.files.R
import me.zhanghai.android.files.compat.use
import me.zhanghai.android.files.file.MimeType
import me.zhanghai.android.files.file.asMimeType
import me.zhanghai.android.files.file.isApk
import me.zhanghai.android.files.file.isImage
import me.zhanghai.android.files.file.isMedia
import me.zhanghai.android.files.file.isPdf
import me.zhanghai.android.files.file.isVideo
import me.zhanghai.android.files.file.lastModifiedInstant
import me.zhanghai.android.files.filelist.isRemotePath
import me.zhanghai.android.files.provider.common.AndroidFileTypeDetector
import me.zhanghai.android.files.provider.common.newInputStream
import me.zhanghai.android.files.provider.content.resolver.ResolverException
import me.zhanghai.android.files.provider.document.documentSupportsThumbnail
import me.zhanghai.android.files.provider.document.isDocumentPath
import me.zhanghai.android.files.provider.document.resolver.DocumentResolver
import me.zhanghai.android.files.provider.ftp.isFtpPath
import me.zhanghai.android.files.provider.linux.isLinuxPath
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.util.getDimensionPixelSize
import me.zhanghai.android.files.util.getPackageArchiveInfoCompat
import me.zhanghai.android.files.util.isGetPackageArchiveInfoCompatible
import me.zhanghai.android.files.util.isMediaMetadataRetrieverCompatible
import me.zhanghai.android.files.util.runWithCancellationSignal
import me.zhanghai.android.files.util.setDataSource
import me.zhanghai.android.files.util.valueCompat
import okio.buffer
import okio.source
import java.io.Closeable
import java.io.IOException
import me.zhanghai.android.files.util.setDataSource as appSetDataSource

/**
 * Reads the file even if it is not local and the setting for thumbnails says not to; the caller has
 * decided that it is small enough.
 */
fun ImageRequest.Builder.readRemoteFile(): ImageRequest.Builder =
    setParameter(PathAttributesFetcher.READ_REMOTE_FILE_KEY, true)

class PathAttributesKeyer : Keyer<Pair<Path, BasicFileAttributes>> {
    override fun key(data: Pair<Path, BasicFileAttributes>, options: Options): String {
        val (path, attributes) = data
        return "$path:${attributes.lastModifiedInstant.toEpochMilli()}"
    }
}

class PathAttributesFetcher(
    private val data: Pair<Path, BasicFileAttributes>,
    private val options: Options,
    private val imageLoader: ImageLoader,
    private val smallAppIconSize: Int,
    private val appIconFetcherFactory: AppIconFetcher.Factory<Path>,
    private val largeAppIconFetcherFactory: AppIconFetcher.Factory<Path>,
    private val videoFrameFetcherFactory: VideoFrameFetcher.Factory<Path>,
    private val pdfPageFetcherFactory: PdfPageFetcher.Factory<Path>
) : Fetcher {
    // Read as a whole without finding a picture, as opposed to failing.
    private var isWithoutPicture = false

    override suspend fun fetch(): FetchResult? {
        val (path, attributes) = data
        val (width, height) = options.size
        // Small images are as quick to decode as their thumbnails.
        val isStored = path.isLinuxPath && options.allowInexactSize
            && options.parameters.value<Boolean>(READ_REMOTE_FILE_KEY) != true
            && attributes.isRegularFile && attributes.size() >= MIN_STORED_FILE_SIZE
            && width is Dimension.Pixels && width.px <= MAX_THUMBNAIL_SIZE
            && height is Dimension.Pixels && height.px <= MAX_THUMBNAIL_SIZE
        if (!isStored) {
            return fetchFile()
        }
        return ThumbnailCache.load(
            path, attributes, options, imageLoader, { fetchFile() }, { isWithoutPicture }
        )
    }

    private suspend fun fetchFile(): FetchResult? {
        val (path, attributes) = data
        val (width, height) = options.size
        // A grid tile on a dense screen is well over MediaStore's MINI_SIZE of 512 pixels.
        val isThumbnail = options.parameters.value<Boolean>(READ_REMOTE_FILE_KEY) != true
            && width is Dimension.Pixels && width.px <= MAX_THUMBNAIL_SIZE
            && height is Dimension.Pixels && height.px <= MAX_THUMBNAIL_SIZE
        if (isThumbnail) {
            width as Dimension.Pixels
            height as Dimension.Pixels
            if (path.isDocumentPath && attributes.documentSupportsThumbnail) {
                val thumbnail = runWithCancellationSignal { signal ->
                    try {
                        DocumentResolver.getThumbnail(
                            path as DocumentResolver.Path, width.px, height.px, signal
                        )
                    } catch (e: ResolverException) {
                        e.printStackTrace()
                        null
                    }
                }
                if (thumbnail != null) {
                    return DrawableResult(
                        thumbnail.toDrawable(options.context.resources), true, path.dataSource
                    )
                }
            }
            if (path.isRemotePath) {
                // FTP doesn't support random access and requires one connection per parallel read.
                val shouldReadRemotePath = !path.isFtpPath
                    && Settings.READ_REMOTE_FILES_FOR_THUMBNAIL.valueCompat
                if (!shouldReadRemotePath) {
                    error("Cannot read $path for thumbnail")
                }
            }
        }
        val mimeType = AndroidFileTypeDetector.getMimeType(data.first, data.second).asMimeType()
        if (isThumbnail && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && path.isLinuxPath
            && MediaStoreThumbnail.isSupported(mimeType)) {
            val stored = runWithCancellationSignal { signal ->
                MediaStoreThumbnail.load(
                    options.context, path.toFile().path, mimeType.isVideo,
                    (width as Dimension.Pixels).px, (height as Dimension.Pixels).px, signal
                )
            }
            if (stored != null) {
                stored.durationMillis?.let { MediaDurations.put(path, attributes, it) }
                return DrawableResult(
                    stored.bitmap.toDrawable(options.context.resources), true, path.dataSource
                )
            }
        }
        when {
            mimeType.isApk && path.isGetPackageArchiveInfoCompatible -> {
                try {
                    val isSmall = width is Dimension.Pixels && width.px <= smallAppIconSize
                    val factory = if (isSmall) appIconFetcherFactory else largeAppIconFetcherFactory
                    val result = factory.create(path, options, imageLoader).fetch()
                    // Otherwise the small icon in the memory cache is stretched for a large view.
                    return if (isSmall && result is DrawableResult) {
                        DrawableResult(result.drawable, true, result.dataSource)
                    } else {
                        result
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
            mimeType.isImage || mimeType == MimeType.GENERIC -> {
                if (isThumbnail && path.isRemotePath
                    && attributes.size() > MAX_REMOTE_THUMBNAIL_FILE_SIZE) {
                    error("$path is too large to read for a thumbnail")
                }
                val inputStream = path.newInputStream()
                return SourceResult(
                    ImageSource(inputStream.source().buffer(), options.context),
                    if (mimeType != MimeType.GENERIC) mimeType.value else null, path.dataSource
                )
            }
            mimeType.isMedia && path.isMediaMetadataRetrieverCompatible -> {
                val embeddedPicture = try {
                    MediaMetadataRetriever().use { retriever ->
                        retriever.setDataSource(path)
                        if (mimeType.isVideo) {
                            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                                ?.toLongOrNull()
                                ?.let { MediaDurations.put(path, attributes, it) }
                        }
                        retriever.embeddedPicture
                            .also { isWithoutPicture = it == null && !mimeType.isVideo }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                    null
                }
                if (embeddedPicture != null) {
                    return SourceResult(
                        ImageSource(
                            embeddedPicture.inputStream().source().buffer(), options.context
                        ), null, path.dataSource
                    )
                }
                if (mimeType.isVideo) {
                    try {
                        return videoFrameFetcherFactory.create(path, options, imageLoader).fetch()
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
            }
            mimeType.isPdf && (path.isLinuxPath || path.isDocumentPath) -> {
                try {
                    return pdfPageFetcherFactory.create(path, options, imageLoader).fetch()
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
        return null
    }

    class Factory(private val context: Context) : Fetcher.Factory<Pair<Path, BasicFileAttributes>> {
        // The largest thumbnail in a list row.
        private val smallAppIconSize = context.getDimensionPixelSize(R.dimen.touch_target_size)

        private val appIconFetcherFactory = PathAppIconFetcherFactory(smallAppIconSize, context)

        // For grid tiles and previews.
        private val largeAppIconFetcherFactory = PathAppIconFetcherFactory(
            context.getDimensionPixelSize(R.dimen.lf_large_app_icon_size), context
        )

        private val videoFrameFetcherFactory = object : VideoFrameFetcher.Factory<Path>() {
            override fun MediaMetadataRetriever.setDataSource(data: Path) {
                appSetDataSource(data)
            }
        }

        private val pdfPageFetcherFactory = object : PdfPageFetcher.Factory<Path>() {
            override fun openParcelFileDescriptor(data: Path): ParcelFileDescriptor =
                when {
                    data.isLinuxPath ->
                        ParcelFileDescriptor.open(data.toFile(), ParcelFileDescriptor.MODE_READ_ONLY)
                    data.isDocumentPath ->
                        DocumentResolver.openParcelFileDescriptor(data as DocumentResolver.Path, "r")
                    else -> throw IllegalArgumentException(data.toString())
                }
        }

        override fun create(
            data: Pair<Path, BasicFileAttributes>,
            options: Options,
            imageLoader: ImageLoader
        ): Fetcher =
            PathAttributesFetcher(
                data, options, imageLoader, smallAppIconSize, appIconFetcherFactory,
                largeAppIconFetcherFactory, videoFrameFetcherFactory, pdfPageFetcherFactory
            )
    }

    private class PathAppIconFetcherFactory(
        iconSize: Int,
        private val context: Context
    ) : AppIconFetcher.Factory<Path>(iconSize, context) {
        override fun getApplicationInfo(data: Path): Pair<ApplicationInfo, Closeable?> {
            val (packageInfo, closeable) = context.packageManager.getPackageArchiveInfoCompat(data, 0)
            val applicationInfo = packageInfo?.applicationInfo
            if (applicationInfo == null) {
                closeable?.close()
                throw IOException("ApplicationInfo is null")
            }
            return applicationInfo to closeable
        }
    }

    companion object {
        internal const val READ_REMOTE_FILE_KEY = "lf#read_remote_file"
        private const val MAX_THUMBNAIL_SIZE = 1024
        private const val MIN_STORED_FILE_SIZE = 64L * 1024
        private const val MAX_REMOTE_THUMBNAIL_FILE_SIZE = 8L * 1024 * 1024
    }
}
