/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

object CategoryClassifier {
    private val archiveTypes = setOf(
        "application/zip", "application/x-zip-compressed", "application/x-rar-compressed",
        "application/vnd.rar", "application/x-7z-compressed", "application/x-tar",
        "application/gzip", "application/x-gzip", "application/x-bzip2", "application/x-xz",
        "application/zstd"
    )
    private val documentTypes = setOf(
        "application/pdf", "application/msword", "application/rtf", "application/epub+zip"
    )
    private val documentPrefixes = listOf(
        "text/", "application/vnd.ms-", "application/vnd.openxmlformats-officedocument.",
        "application/vnd.oasis.opendocument."
    )

    // By name, because MediaStore gives the app bundles no MIME type of their own.
    private val installerExtensions = listOf("apk", "apks", "xapk", "apkm")

    fun isInstaller(path: String): Boolean =
        installerExtensions.any { path.endsWith(".$it", ignoreCase = true) }

    /** The category the file at [path] is counted under: installers first, then by MIME type. */
    fun classify(mimeType: String?, path: String?): StorageCategory? =
        if (path != null && isInstaller(path)) StorageCategory.INSTALLERS else classify(mimeType)

    /** The category a file of this MIME type is counted under, or null when it has none. */
    fun classify(mimeType: String?): StorageCategory? {
        val type = mimeType?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        return when {
            type.startsWith("image/") -> StorageCategory.IMAGES
            type.startsWith("video/") -> StorageCategory.VIDEOS
            type.startsWith("audio/") -> StorageCategory.AUDIO
            type in archiveTypes -> StorageCategory.ARCHIVES
            type in documentTypes || documentPrefixes.any { type.startsWith(it) } ->
                StorageCategory.DOCUMENTS
            else -> null
        }
    }

    /**
     * The MediaStore WHERE clause matching the files [classify] puts under [category];
     * null for categories that cannot be listed (apps, other).
     */
    fun selection(category: StorageCategory): String? {
        val column = "mime_type"
        fun prefix(value: String) = "$column LIKE '$value%'"
        fun anyOf(values: Collection<String>) =
            "$column IN (" + values.sorted().joinToString(",") { "'$it'" } + ")"
        // LIKE ignores ASCII case.
        val installers = installerExtensions.joinToString(" OR ", "(", ")") { "_data LIKE '%.$it'" }
        return when (category) {
            StorageCategory.IMAGES -> prefix("image/")
            StorageCategory.VIDEOS -> prefix("video/")
            StorageCategory.AUDIO -> prefix("audio/")
            StorageCategory.INSTALLERS -> installers
            // A bundle that was saved with a zip type is still listed as an installer only.
            StorageCategory.ARCHIVES -> anyOf(archiveTypes) + " AND NOT " + installers
            StorageCategory.DOCUMENTS ->
                (documentPrefixes.map { prefix(it) } + anyOf(documentTypes)).joinToString(" OR ")
                    .let { "($it)" }
            StorageCategory.APPS, StorageCategory.OTHER -> null
        }
    }
}
