/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import java8.nio.file.Path
import me.zhanghai.android.files.compat.DocumentsContractCompat
import me.zhanghai.android.files.navigation.NavigationRootMapLiveData
import me.zhanghai.android.files.provider.archive.archiveFile
import me.zhanghai.android.files.provider.archive.isArchivePath
import me.zhanghai.android.files.provider.content.resolver.ResolverException
import me.zhanghai.android.files.provider.document.isDocumentPath
import me.zhanghai.android.files.provider.document.resolver.DocumentResolver
import me.zhanghai.android.files.provider.linux.isLinuxPath

/**
 * The path as other apps take it. Network storage and most document providers have no such path
 * and give a URI; for a file in an archive only the part up to the archive exists for others.
 */
fun Path.toCopyablePath(): String =
    when {
        isLinuxPath -> toFile().path
        isArchivePath -> CopyPaths.inArchive(archiveFile.toCopyablePath(), toString())
        isDocumentPath -> {
            val document = this as DocumentResolver.Path
            documentTreePath(document.treeUri, toString())
                ?: documentUri(document)
                ?: toUri().toString()
        }
        else -> toUri().toString()
    }

/** Android's own content URI; [Path.toUri] gives one that only this app understands. */
private fun documentUri(path: DocumentResolver.Path): String? =
    try {
        DocumentResolver.getDocumentUri(path).toString()
    } catch (e: ResolverException) {
        e.printStackTrace()
        null
    }

private fun documentTreePath(treeUri: Uri, path: String): String? {
    if (treeUri.authority != DocumentsContractCompat.EXTERNAL_STORAGE_PROVIDER_AUTHORITY) {
        return null
    }
    return CopyPaths.inExternalStorage(
        DocumentsContract.getTreeDocumentId(treeUri), path,
        Environment.getExternalStorageDirectory().path
    )
}

/** A storage volume by its name; its folder is called "0" or "1234-5678" on disk. */
fun Path.getDisplayName(context: Context): String =
    NavigationRootMapLiveData.value?.get(this)?.getName(context) ?: name

object CopyPaths {
    fun inArchive(archiveFile: String, entry: String): String =
        join(archiveFile, entry)

    /** [treeId] is a document ID like "primary:DCIM", and [path] is below that folder. */
    fun inExternalStorage(treeId: String, path: String, primaryStorage: String): String? {
        val separator = treeId.indexOf(':')
        if (separator <= 0) {
            return null
        }
        val volume = when (val root = treeId.substring(0, separator)) {
            "primary" -> primaryStorage
            "home" -> "$primaryStorage/Documents"
            else -> "/storage/$root"
        }
        return join(join(volume, treeId.substring(separator + 1)), path)
    }

    private fun join(parent: String, child: String): String {
        val name = child.trim('/')
        return if (name.isEmpty()) parent else "${parent.trimEnd('/')}/$name"
    }
}
