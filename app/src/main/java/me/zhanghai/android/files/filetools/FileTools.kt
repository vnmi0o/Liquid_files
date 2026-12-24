/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filetools

import android.content.Context
import android.os.Build
import java8.nio.file.Path
import me.zhanghai.android.files.R
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.provider.archive.isArchivePath
import me.zhanghai.android.files.util.startActivitySafe

/** For everything the tools log. */
const val FILE_TOOLS_TAG = "LiquidFiles"

enum class FileTool { IMAGES_TO_PDF, SCAN_TO_PDF, MERGE_PDFS }

/** Which tools the menus of files offer. */
object FileTools {
    /** More paths than this do not fit into an intent. */
    const val MAX_FILES = 500

    val ITEMS = linkedMapOf(
        R.id.action_images_to_pdf to FileTool.IMAGES_TO_PDF,
        R.id.action_merge_pdfs to FileTool.MERGE_PDFS
    )

    const val PDF_TYPE = "application/pdf"

    val IMAGE_TYPES = listOf(
        "image/jpeg", "image/png", "image/webp", "image/heic", "image/heif", "image/gif",
        "image/bmp", "image/x-ms-bmp"
    ) + if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) listOf("image/avif") else emptyList()

    fun idsFor(mimeTypes: List<String>): Set<Int> =
        when {
            mimeTypes.isEmpty() || mimeTypes.size > MAX_FILES -> emptySet()
            mimeTypes.all { it in IMAGE_TYPES } -> setOf(R.id.action_images_to_pdf)
            mimeTypes.size > 1 && mimeTypes.all { it == PDF_TYPE } ->
                setOf(R.id.action_merge_pdfs)
            else -> emptySet()
        }

    fun ids(files: Collection<FileItem>): Set<Int> =
        if (files.size > MAX_FILES || files.any {
                it.attributes.isDirectory || it.path.isArchivePath || it.path.fileSystem.isReadOnly
            }) {
            emptySet()
        } else {
            idsFor(files.map { it.mimeType.value })
        }

    fun open(itemId: Int, files: Collection<FileItem>, context: Context) {
        val tool = ITEMS[itemId] ?: return
        context.startActivitySafe(
            FileToolActivity.createIntent(context, tool, files.map { it.path }, null)
        )
    }

    fun scan(folder: Path, context: Context) {
        context.startActivitySafe(
            FileToolActivity.createIntent(context, FileTool.SCAN_TO_PDF, emptyList(), folder)
        )
    }
}
