/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.preview

import me.zhanghai.android.files.file.asMimeType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewPolicyTest {
    private fun tap(
        isDirectory: Boolean = false,
        opensInApp: Boolean = false,
        isPicking: Boolean = false,
        isPaneShown: Boolean = false,
        isPreviewed: Boolean = false
    ): TapAction =
        PreviewPolicy.tapAction(isDirectory, opensInApp, isPicking, isPaneShown, isPreviewed)

    @Test
    fun aTapPreviewsFilesAndOpensFolders() {
        assertEquals(TapAction.PREVIEW_IN_SHEET, tap())
        assertEquals(TapAction.OPEN, tap(isDirectory = true))
        assertEquals(TapAction.OPEN, tap(opensInApp = true))
        assertEquals(TapAction.OPEN, tap(isPicking = true))
    }

    @Test
    fun thePaneOpensOnTheSecondTap() {
        assertEquals(TapAction.PREVIEW_IN_PANE, tap(isPaneShown = true))
        assertEquals(TapAction.OPEN, tap(isPaneShown = true, isPreviewed = true))
        assertEquals(TapAction.OPEN, tap(isDirectory = true, isPaneShown = true))
        assertEquals(TapAction.PREVIEW_IN_PANE, tap(opensInApp = true, isPaneShown = true))
    }

    @Test
    fun kinds() {
        assertEquals(PreviewKind.IMAGE, PreviewPolicy.kind("image/jpeg".asMimeType()))
        assertEquals(PreviewKind.PDF, PreviewPolicy.kind("application/pdf".asMimeType()))
        assertEquals(PreviewKind.VIDEO, PreviewPolicy.kind("video/mp4".asMimeType()))
        assertEquals(PreviewKind.TEXT, PreviewPolicy.kind("text/plain".asMimeType()))
        assertEquals(PreviewKind.AUDIO, PreviewPolicy.kind("audio/mpeg".asMimeType()))
        assertEquals(PreviewKind.INFO, PreviewPolicy.kind("application/zip".asMimeType()))
    }

    @Test
    fun localFilesLoadAtOnce() {
        assertEquals(PreviewLoad.NOW, PreviewPolicy.load(PreviewKind.PDF, true, Long.MAX_VALUE))
        assertEquals(PreviewLoad.NEVER, PreviewPolicy.load(PreviewKind.INFO, true, 1))
    }

    @Test
    fun remoteFilesAreNeverFetchedWholeWhenLarge() {
        val limit = PreviewPolicy.MAX_REMOTE_BYTES
        assertEquals(PreviewLoad.WHEN_SETTLED, PreviewPolicy.load(PreviewKind.IMAGE, false, limit))
        assertEquals(PreviewLoad.NEVER, PreviewPolicy.load(PreviewKind.IMAGE, false, limit + 1))
        assertEquals(PreviewLoad.NEVER, PreviewPolicy.load(PreviewKind.PDF, false, 1))
        assertEquals(PreviewLoad.NEVER, PreviewPolicy.load(PreviewKind.VIDEO, false, 1))
        assertEquals(
            PreviewLoad.WHEN_SETTLED, PreviewPolicy.load(PreviewKind.TEXT, false, Long.MAX_VALUE)
        )
    }

    @Test
    fun longImages() {
        assertTrue(PreviewPolicy.isLongImage(1000, 2500))
        assertFalse(PreviewPolicy.isLongImage(1080, 2400))
        assertFalse(PreviewPolicy.isLongImage(0, 0))
    }
}
