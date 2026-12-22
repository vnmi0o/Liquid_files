/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.preview

import androidx.fragment.app.FragmentActivity
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.file.fileProviderUri
import me.zhanghai.android.files.filelist.FileListActivity
import me.zhanghai.android.files.filelist.listablePath
import me.zhanghai.android.files.util.createInstallPackageIntent
import me.zhanghai.android.files.util.createSendStreamIntent
import me.zhanghai.android.files.util.createViewIntent
import me.zhanghai.android.files.util.extraPath
import me.zhanghai.android.files.util.startActivitySafe
import me.zhanghai.android.files.util.withChooser

/** For a preview shown by a screen that has no list of files to offer. */
internal class StandalonePreviewListener(
    private val activity: FragmentActivity
) : PreviewDialogFragment.Listener {
    override val previewFiles: List<FileItem>
        get() = emptyList()

    override fun openFile(file: FileItem) {
        activity.startActivitySafe(
            file.path.fileProviderUri.createViewIntent(file.mimeType)
                .apply { extraPath = file.path }
        )
    }

    override fun shareFile(file: FileItem) {
        activity.startActivitySafe(
            listOf(file.path.fileProviderUri).createSendStreamIntent(listOf(file.mimeType))
                .withChooser()
        )
    }

    override fun installApk(file: FileItem) {
        activity.startActivitySafe(file.path.fileProviderUri.createInstallPackageIntent())
    }

    override fun viewApk(file: FileItem) {
        activity.startActivitySafe(FileListActivity.createViewIntent(file.listablePath))
    }
}
