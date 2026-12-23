/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.preview

import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.file.MimeType
import me.zhanghai.android.files.file.MimeTypeIcon
import me.zhanghai.android.files.file.icon
import me.zhanghai.android.files.file.isAudio
import me.zhanghai.android.files.file.isPdf
import me.zhanghai.android.files.file.isVideo

/** What a preview shows for a file. [INFO] is the icon or cover with the file's facts. */
enum class PreviewKind { IMAGE, PDF, TEXT, VIDEO, AUDIO, INFO }

/** When the contents of a file may be read for its preview. */
enum class PreviewLoad { NOW, WHEN_SETTLED, NEVER }

/** What a tap on an item does while nothing is selected. */
enum class TapAction { OPEN, PREVIEW_IN_PANE, PREVIEW_IN_SHEET }

object PreviewPolicy {
    /** The most a network or archive picture may weigh before it is no longer fetched unasked. */
    const val MAX_REMOTE_BYTES = 8L * 1024 * 1024

    fun kind(mimeType: MimeType): PreviewKind =
        when {
            // Drawings from office suites share the image icon but cannot be decoded.
            mimeType.type == "image" -> PreviewKind.IMAGE
            mimeType.isPdf -> PreviewKind.PDF
            mimeType.isVideo -> PreviewKind.VIDEO
            mimeType.isAudio -> PreviewKind.AUDIO
            mimeType.icon == MimeTypeIcon.CODE || mimeType.icon == MimeTypeIcon.TEXT ->
                PreviewKind.TEXT
            mimeType.type == "text" && mimeType.icon != MimeTypeIcon.DOCUMENT -> PreviewKind.TEXT
            else -> PreviewKind.INFO
        }

    /**
     * Local files load at once. Elsewhere, text only needs its beginning and small pictures are
     * cheap; a PDF or a video would have to be fetched whole.
     */
    fun load(kind: PreviewKind, isLocal: Boolean, size: Long): PreviewLoad =
        when {
            kind == PreviewKind.INFO -> PreviewLoad.NEVER
            isLocal -> PreviewLoad.NOW
            kind == PreviewKind.TEXT -> PreviewLoad.WHEN_SETTLED
            kind == PreviewKind.IMAGE && size <= MAX_REMOTE_BYTES -> PreviewLoad.WHEN_SETTLED
            else -> PreviewLoad.NEVER
        }

    /**
     * A tap previews a file and a second one opens it. Folders open at once, and so do archives
     * unless the pane is there, as they stay in this app. A picker picks.
     */
    fun tapAction(
        isDirectory: Boolean,
        opensInApp: Boolean,
        isPicking: Boolean,
        isPaneShown: Boolean,
        isPreviewed: Boolean
    ): TapAction =
        when {
            isPicking || isDirectory -> TapAction.OPEN
            isPaneShown -> if (isPreviewed) TapAction.OPEN else TapAction.PREVIEW_IN_PANE
            opensInApp -> TapAction.OPEN
            else -> TapAction.PREVIEW_IN_SHEET
        }

    /** Whether a preview of [old] still holds for [new]. */
    fun isSameContents(old: FileItem, new: FileItem): Boolean =
        old.path == new.path && old.attributes.size() == new.attributes.size() &&
            old.attributes.lastModifiedTime() == new.attributes.lastModifiedTime()

    /** A long screenshot is shown at full width and scrolls; whole, it would be a thin strip. */
    fun isLongImage(width: Int, height: Int): Boolean =
        width > 0 && height > 0 && height >= width * 5L / 2
}
