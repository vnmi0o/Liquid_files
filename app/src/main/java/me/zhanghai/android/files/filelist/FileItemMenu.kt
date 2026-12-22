/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.view.Menu
import me.zhanghai.android.files.R
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.provider.archive.isArchivePath

/** What the menu of one file offers and does, in its row and in the preview pane. */
object FileItemMenu {
    /** For [menu] inflated from R.menu.file_item. */
    fun prepare(menu: Menu, file: FileItem, isPicking: Boolean) {
        val isDirectory = file.attributes.isDirectory
        val isReadOnly = file.path.fileSystem.isReadOnly
        val isArchivePath = file.path.isArchivePath
        menu.findItem(R.id.action_preview).isVisible = !isDirectory
        menu.findItem(R.id.action_cut).isVisible = !isPicking && !isReadOnly
        menu.findItem(R.id.action_copy)
            .setTitle(if (isArchivePath) R.string.file_item_action_extract else R.string.copy)
            .isVisible = !isPicking
        menu.findItem(R.id.action_delete).isVisible = !isReadOnly
        menu.findItem(R.id.action_rename).isVisible = !isReadOnly
        menu.findItem(R.id.action_extract).isVisible = file.isArchiveFile
        menu.findItem(R.id.action_archive).isVisible = !isArchivePath
        menu.findItem(R.id.action_add_bookmark).isVisible = isDirectory
        // A folder cannot be shared.
        menu.findItem(R.id.action_share).isVisible = !isDirectory
        menu.findItem(R.id.action_add_favorite).isVisible = isDirectory
        menu.findItem(R.id.action_folder_color).isVisible = isDirectory
    }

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
            R.id.action_create_shortcut -> listener.createShortcut(file)
            R.id.action_properties -> listener.showPropertiesDialog(file)
            else -> return false
        }
        return true
    }
}
