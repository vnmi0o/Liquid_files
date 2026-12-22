/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.preview

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Build
import android.provider.MediaStore
import android.text.format.DateUtils
import me.zhanghai.android.files.R
import me.zhanghai.android.files.compat.longVersionCodeCompat
import me.zhanghai.android.files.compat.use
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.file.fileSize
import me.zhanghai.android.files.file.formatLong
import me.zhanghai.android.files.file.formatShort
import me.zhanghai.android.files.file.isApk
import me.zhanghai.android.files.file.isMedia
import me.zhanghai.android.files.file.isVideo
import me.zhanghai.android.files.filelist.getMimeTypeName
import me.zhanghai.android.files.filelist.isLocalPath
import me.zhanghai.android.files.filelist.toUserFriendlyString
import me.zhanghai.android.files.provider.common.newInputStream
import me.zhanghai.android.files.provider.linux.isLinuxPath
import me.zhanghai.android.files.util.getPackageArchiveInfoCompat
import me.zhanghai.android.files.util.getStringArray
import me.zhanghai.android.files.util.isGetPackageArchiveInfoCompatible
import me.zhanghai.android.files.util.setDataSource
import java.io.IOException
import java.time.Instant

/** The facts about a file that a preview lists, as string resources for labels and values. */
internal object PreviewDetails {
    /** Size and date in one line. */
    fun summary(file: FileItem, context: Context): String =
        listOf(
            file.attributes.fileSize.formatHumanReadable(context),
            file.attributes.lastModifiedTime().toInstant().formatShort(context)
        ).joinToString(context.getString(R.string.file_item_description_separator))

    /** What is known without opening the file. */
    fun basic(file: FileItem, context: Context): List<Pair<Int, String>> =
        listOfNotNull(
            R.string.file_properties_basic_type to file.getMimeTypeName(context),
            R.string.file_properties_basic_size to
                file.attributes.fileSize.formatHumanReadable(context),
            R.string.file_properties_basic_last_modification_time to
                file.attributes.lastModifiedTime().toInstant().formatLong(),
            file.path.parent?.let { R.string.lf_preview_info_where to it.toUserFriendlyString() }
        )

    /** What the file itself says. Blocking; empty for files that are not on this device. */
    fun fromContents(file: FileItem, context: Context): List<Pair<Int, String>> {
        if (!file.path.isLocalPath || !file.attributes.isRegularFile) {
            return emptyList()
        }
        val kind = PreviewPolicy.kind(file.mimeType)
        return try {
            when {
                file.mimeType.isApk -> apk(file, context)
                file.mimeType.isMedia -> media(file, context)
                kind == PreviewKind.IMAGE -> image(file, context)
                kind == PreviewKind.PDF && PdfDocument.isSupported -> {
                    val document = PdfDocument.open(file.path)
                    document.close()
                    listOf(R.string.lf_preview_info_pages to document.pageCount.toString())
                }
                else -> emptyList()
            }
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }
    }

    /** When the system first saw the file and which app made it. Blocking; often unknown. */
    fun fromMediaStore(file: FileItem, context: Context): List<Pair<Int, String>> {
        if (!file.path.isLinuxPath) {
            return emptyList()
        }
        val hasOwner = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val columns = listOfNotNull(
            MediaStore.MediaColumns.DATE_ADDED,
            if (hasOwner) MediaStore.MediaColumns.OWNER_PACKAGE_NAME else null
        )
        val details = mutableListOf<Pair<Int, String>>()
        try {
            context.contentResolver.query(
                MediaStore.Files.getContentUri("external"), columns.toTypedArray(),
                "${MediaStore.MediaColumns.DATA} = ?", arrayOf(file.path.toFile().path), null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val added = cursor.getLong(0)
                    if (added > 0) {
                        details += R.string.lf_preview_info_added to
                            Instant.ofEpochSecond(added).formatLong()
                    }
                    val owner = if (hasOwner) cursor.getString(1) else null
                    owner?.let { appName(it, context) }
                        ?.let { details += R.string.lf_preview_info_source to it }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return details
    }

    /** Null for an app that is gone or that the system does not let this one see. */
    private fun appName(packageName: String, context: Context): String? =
        try {
            val packageManager = context.packageManager
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(packageName, 0))
                .toString()
        } catch (e: Exception) {
            null
        }

    /** Throws when the package cannot be read. */
    private fun apk(file: FileItem, context: Context): List<Pair<Int, String>> {
        if (!file.path.isGetPackageArchiveInfoCompatible) {
            return emptyList()
        }
        val packageManager = context.packageManager
        val (packageInfo, closeable) = packageManager.getPackageArchiveInfoCompat(file.path, 0)
        try {
            val applicationInfo = packageInfo?.applicationInfo
                ?: throw IOException("${file.path} is not a readable package")
            val installed = try {
                packageManager.getPackageInfo(packageInfo.packageName, 0)
            } catch (e: PackageManager.NameNotFoundException) {
                null
            }
            val versions = context.getStringArray(R.array.file_properites_apk_sdk_version_names)
            return listOf(
                R.string.lf_preview_apk_app to
                    applicationInfo.loadLabel(packageManager).toString(),
                R.string.file_properties_apk_version to version(packageInfo, context),
                R.string.lf_preview_apk_installed to if (installed != null) {
                    version(installed, context)
                } else {
                    context.getString(R.string.lf_preview_apk_not_installed)
                },
                R.string.file_properties_apk_package_name to packageInfo.packageName,
                R.string.file_properties_apk_min_sdk_version to
                    versions[applicationInfo.minSdkVersion.coerceIn(versions.indices)]
            )
        } finally {
            closeable?.close()
        }
    }

    private fun version(packageInfo: PackageInfo, context: Context): String =
        context.getString(
            R.string.file_properties_apk_version_format, packageInfo.versionName ?: "?",
            packageInfo.longVersionCodeCompat
        )

    private fun image(file: FileItem, context: Context): List<Pair<Int, String>> {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        file.path.newInputStream().use { BitmapFactory.decodeStream(it, null, options) }
        return listOfNotNull(dimensions(options.outWidth, options.outHeight, context))
    }

    private fun media(file: FileItem, context: Context): List<Pair<Int, String>> =
        MediaMetadataRetriever().use { retriever ->
            retriever.setDataSource(file.path)
            fun value(key: Int): String? =
                retriever.extractMetadata(key)?.takeIf { it.isNotBlank() }
            fun number(key: Int): Int = value(key)?.toIntOrNull() ?: 0
            val duration = value(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                ?.let { R.string.lf_preview_info_duration to DateUtils.formatElapsedTime(it / 1000) }
            val more = if (file.mimeType.isVideo) {
                val width = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                val height = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                when (number(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)) {
                    90, 270 -> dimensions(height, width, context)
                    else -> dimensions(width, height, context)
                }
            } else {
                value(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                    ?.let { R.string.lf_preview_info_artist to it }
            }
            listOfNotNull(duration, more)
        }

    private fun dimensions(width: Int, height: Int, context: Context): Pair<Int, String>? =
        if (width > 0 && height > 0) {
            R.string.lf_preview_info_dimensions to
                context.getString(R.string.lf_preview_dimensions_format, width, height)
        } else {
            null
        }
}
