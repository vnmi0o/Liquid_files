/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.view.Menu
import android.view.MenuItem
import me.zhanghai.android.files.R
import me.zhanghai.android.files.editcopy.ImageConvertDialogFragment
import me.zhanghai.android.files.editcopy.PdfPasswordDialogFragment
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.filetools.FileTools
import me.zhanghai.android.files.provider.archive.isArchivePath
import me.zhanghai.android.files.provider.linux.isLinuxPath

/** What the menu of one file offers and does, for the selection bar and the preview pane. */
object FileItemMenu {
    /** The actions that the selection bar shows as buttons, so "More" leaves them out. */
    val BAR_IDS = setOf(
        R.id.action_share, R.id.action_cut, R.id.action_copy, R.id.action_delete
    )

    fun ids(
        isDirectory: Boolean,
        isReadOnly: Boolean,
        isArchivePath: Boolean,
        isArchiveFile: Boolean,
        isPicking: Boolean,
        canSync: Boolean = false
    ): Set<Int> = buildSet {
        if (!isDirectory) add(R.id.action_preview)
        add(R.id.action_open_with)
        if (!isReadOnly) add(R.id.action_rename)
        // While picking there is nowhere to paste.
        if (!isPicking) {
            if (!isReadOnly) add(R.id.action_cut)
            add(R.id.action_copy)
            if (isArchiveFile) add(R.id.action_extract)
        }
        if (!isReadOnly) add(R.id.action_delete)
        if (!isArchivePath) add(R.id.action_archive)
        // A folder cannot be shared.
        if (!isDirectory) add(R.id.action_share)
        add(R.id.action_copy_path)
        if (isDirectory) {
            add(R.id.action_add_bookmark)
            add(R.id.action_add_favorite)
            add(R.id.action_folder_color)
            if (canSync && !isPicking) add(R.id.action_sync_folder)
        }
        add(R.id.action_create_shortcut)
        add(R.id.action_properties)
    }

    /** [canSync] is whether the screen asking can lead to the Sync tab. */
    fun ids(file: FileItem, isPicking: Boolean, canSync: Boolean = false): Set<Int> =
        ids(
            file.attributes.isDirectory, file.path.fileSystem.isReadOnly, file.path.isArchivePath,
            file.isArchiveFile, isPicking, canSync && file.path.isLinuxPath
        ) + if (isPicking) {
            emptySet()
        } else {
            FileTools.ids(listOf(file)) + editCopyIds(listOf(file))
        }

    /** The tools that save a changed copy beside the original. */
    fun editCopyIds(files: Collection<FileItem>): Set<Int> =
        buildSet {
            if (ImageConvertDialogFragment.isApplicable(files)) {
                add(R.id.action_image_convert)
            }
            if (PdfPasswordDialogFragment.isApplicable(files)) {
                add(R.id.action_pdf_password)
            }
        }

    /** For [menu] inflated from R.menu.file_item. */
    fun prepare(menu: Menu, file: FileItem, isPicking: Boolean, canSync: Boolean) {
        val ids = ids(file, isPicking, canSync)
        for (item in menu.items) {
            item.isVisible = item.itemId in ids
        }
        menu.findItem(R.id.action_copy).setTitle(
            if (file.path.isArchivePath) R.string.file_item_action_extract else R.string.copy
        )
    }

    val Menu.items: List<MenuItem>
        get() = (0 until size()).map { getItem(it) }

    /** Whether the selection has done its job; these three end it when they are carried out. */
    fun endsSelection(itemId: Int): Boolean =
        itemId != R.id.action_rename && itemId != R.id.action_archive &&
            itemId != R.id.action_delete

    fun perform(itemId: Int, file: FileItem, listener: FileListAdapter.Listener): Boolean {
        when (itemId) {
            R.id.action_preview -> listener.previewFile(file)
            R.id.action_open_with -> listener.openFileWith(file)
            R.id.action_cut -> listener.cutFile(file)
            R.id.action_copy -> listener.copyFile(file)
            R.id.action_delete -> listener.confirmDeleteFile(file)
            R.id.action_rename -> listener.showRenameFileDialog(file)
            R.id.action_extract -> listener.extractFile(file)
            R.id.action_archive -> listener.showCreateArchiveDialog(file)
            R.id.action_share -> listener.shareFile(file)
            R.id.action_copy_path -> listener.copyPath(file)
            R.id.action_add_bookmark -> listener.addBookmark(file)
            R.id.action_add_favorite -> listener.addFavorite(file)
            R.id.action_folder_color -> listener.showFolderColorDialog(file)
            R.id.action_sync_folder -> listener.syncFolder(file)
            R.id.action_create_shortcut -> listener.createShortcut(file)
            R.id.action_properties -> listener.showPropertiesDialog(file)
            in FileTools.ITEMS -> listener.openFileTool(itemId, file)
            R.id.action_image_convert -> listener.convertImage(file)
            R.id.action_pdf_password -> listener.changePdfPassword(file)
            else -> return false
        }
        return true
    }
}
