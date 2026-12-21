/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.navigation

/**
 * Finds where the device keeps screenshots. Stock Android uses Pictures/Screenshots while Samsung
 * (One UI) uses DCIM/Screenshots, so a single hard-coded path leaves the sidebar entry pointing at
 * a folder that does not exist.
 */
object ScreenshotsDirectory {
    /** Folders relative to the shared storage root, most likely first. */
    val CANDIDATE_RELATIVE_PATHS = listOf(
        "Pictures/Screenshots", "DCIM/Screenshots", "Pictures/Screenshot", "DCIM/Screenshot"
    )

    /**
     * Returns the first candidate under [storageRoot] for which [isDirectory] is true, or the
     * stock-Android location when none exists yet (so the entry still has a sensible target).
     */
    fun resolve(storageRoot: String, isDirectory: (String) -> Boolean): String {
        val root = storageRoot.trimEnd('/')
        val candidates = CANDIDATE_RELATIVE_PATHS.map { "$root/$it" }
        return candidates.firstOrNull(isDirectory) ?: candidates.first()
    }
}
