/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

/** Which source chip the files of an owner package belong to. */
object RecentOwners {
    const val SCREENSHOTS = "group:screenshots"
    const val SAVED = "group:saved"
    const val DOWNLOADS = "group:downloads"

    private val groups = mapOf(
        "com.android.systemui" to SCREENSHOTS,
        "com.samsung.android.app.smartcapture" to SCREENSHOTS,
        "com.hihonor.HnMultiScreenShot" to SCREENSHOTS,
        // Files saved through Android's file picker.
        "com.android.externalstorage" to SAVED,
        "com.android.documentsui" to SAVED,
        "com.google.android.documentsui" to SAVED,
        "com.android.providers.downloads" to DOWNLOADS,
        "com.android.providers.downloads.ui" to DOWNLOADS
    )

    // These own files that merely turned up, which says nothing about where they came from.
    private val unnamed = setOf(
        "com.android.providers.media",
        "com.android.providers.media.module",
        "com.google.android.providers.media.module",
        "com.android.shell"
    )

    /** A group for system owners, else the package itself; null when there should be no chip. */
    fun sourceKey(packageName: String?): String? =
        if (packageName == null || packageName in unnamed) {
            null
        } else {
            groups[packageName] ?: packageName
        }
}

/** Everything one load found; the screen's choices only filter this. */
data class RecentsData(
    /** Newest first. */
    val files: List<RecentEntry> = emptyList(),
    val folders: List<RecentEntry> = emptyList(),
    val choices: List<RecentSource> = emptyList()
)

data class RecentsState(
    val mode: RecentsMode,
    val sources: RecentSources = RecentSources(),
    val entries: List<RecentEntry> = emptyList(),
    /** False until the first load, when an empty list does not yet mean there is nothing. */
    val isLoaded: Boolean = false
)

object RecentsContent {
    private const val FILE_LIMIT = 60
    private const val TOTAL_LIMIT = 80
    private const val MAX_SOURCES = 8

    /**
     * The sources behind [files], the most recently active first. [label] is only asked until there
     * are enough; sources it cannot name are left out.
     */
    fun choices(files: List<RecentEntry>, label: (String) -> String?): List<RecentSource> =
        files.asSequence()
            .mapNotNull { RecentOwners.sourceKey(it.sourcePackage) }
            .distinct()
            .mapNotNull { key -> label(key)?.let { RecentSource(key, it) } }
            .take(MAX_SOURCES)
            .toList()

    fun state(data: RecentsData, mode: RecentsMode, wantedSource: String?): RecentsState {
        // Folders are not made by an app, and a single source is nothing to choose between.
        val choices = if (mode == RecentsMode.FOLDERS || data.choices.size < 2) {
            emptyList()
        } else {
            data.choices
        }
        val selected = wantedSource?.takeIf { wanted -> choices.any { it.key == wanted } }
        val files = data.files.asSequence()
            .filter { selected == null || RecentOwners.sourceKey(it.sourcePackage) == selected }
            .take(FILE_LIMIT)
            .toList()
        val folders = if (selected != null) emptyList() else data.folders
        return RecentsState(
            mode, RecentSources(choices, selected),
            RecentsMerger.merge(files, folders, TOTAL_LIMIT, mode), isLoaded = true
        )
    }
}
