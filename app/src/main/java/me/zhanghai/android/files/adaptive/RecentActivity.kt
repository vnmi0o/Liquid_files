/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import java.io.File

/** When files were last in use, put together from everything that knows of one. */
object RecentActivity {
    class DocumentFolder(val path: String, val sourcePackage: String)

    // Received files that the media index keeps from other apps, because of a .nomedia file.
    val documentFolders = listOf(
        DocumentFolder(
            "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents", "com.whatsapp"
        ),
        DocumentFolder(
            "Android/media/com.whatsapp.w4b/WhatsApp Business/Media/WhatsApp Business Documents",
            "com.whatsapp.w4b"
        )
    )

    // The folder itself and its Private and Sent folders.
    private const val DOCUMENT_DEPTH = 2

    /**
     * When a file last arrived or was changed. A copied or synced file keeps its old changed time,
     * and a changed time still to come says nothing.
     */
    fun timeOf(addedMillis: Long, modifiedMillis: Long, nowMillis: Long): Long =
        if (modifiedMillis > nowMillis) addedMillis else maxOf(addedMillis, modifiedMillis)

    /** One entry a path, with its latest time and its maker if any knows it; newest first. */
    fun newest(entries: List<RecentEntry>, limit: Int): List<RecentEntry> =
        entries.groupBy { it.path }.values
            .map { same ->
                same.maxByOrNull { it.lastActivityMillis }!!
                    .copy(sourcePackage = same.firstNotNullOfOrNull { it.sourcePackage })
            }
            .sortedWith(compareByDescending<RecentEntry> { it.lastActivityMillis }.thenBy { it.path })
            .take(limit)

    /** Blocking. The files of [documentFolders] below [storageRoot]. */
    fun documents(storageRoot: File): List<RecentEntry> =
        documentFolders.flatMap { folder ->
            File(storageRoot, folder.path).walkTopDown()
                .maxDepth(DOCUMENT_DEPTH)
                .filter { it.isFile && !it.name.startsWith(".") }
                .map { RecentEntry(it.path, false, it.lastModified(), folder.sourcePackage) }
                .toList()
        }
}
