/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import me.zhanghai.android.files.home.HiddenPaths
import me.zhanghai.android.files.home.PrivatePaths
import me.zhanghai.android.files.provider.common.PrioritizedSearch
import me.zhanghai.android.files.provider.common.SearchBatcher
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.util.zip.CRC32

/**
 * The names of everything on one storage volume, folder by folder, in the order the search walk
 * visits them, so that the first matches found are also the best ones. A search reads it front to
 * back, matching names exactly as the walk does.
 */
class FileNameIndex(val root: String, val builtAtMillis: Long, val folders: List<Folder>) {
    /** [path] is relative to the root, and empty for the root itself. */
    class Folder(val path: String, val names: List<String>)

    class Child(val name: String, val isDirectory: Boolean)

    /**
     * Paths of the entries below [directory] whose name contains [query]. Dot files are left out
     * unless [showHidden], so that they can't use up the [limit].
     */
    fun search(
        directory: String,
        query: String,
        showHidden: Boolean,
        limit: Int,
        isCanceled: () -> Boolean = { false }
    ): List<String> {
        val results = mutableListOf<String>()
        if (query.isEmpty()) {
            return results
        }
        val base = directory.trimEnd('/')
        for (folder in folders) {
            if (isCanceled()) {
                break
            }
            val folderPath = if (folder.path.isEmpty()) root else "$root/${folder.path}"
            if (folderPath != base && !folderPath.startsWith("$base/")) {
                continue
            }
            for (name in folder.names) {
                if (name.contains(query, true) && (showHidden || !name.startsWith("."))) {
                    results += "$folderPath/$name"
                    if (results.size >= limit) {
                        return results
                    }
                }
            }
        }
        return results
    }

    fun encode(): ByteArray {
        val bytes = ByteArrayOutputStream()
        val output = DataOutputStream(bytes)
        output.writeInt(MAGIC)
        output.writeInt(VERSION)
        output.writeUTF(root)
        output.writeLong(builtAtMillis)
        output.writeInt(folders.size)
        for (folder in folders) {
            output.writeUTF(folder.path)
            output.writeInt(folder.names.size)
            for (name in folder.names) {
                output.writeUTF(name)
            }
        }
        output.writeLong(checksum(bytes.toByteArray()))
        return bytes.toByteArray()
    }

    companion object {
        private const val MAGIC = 0x4C464958 // "LFIX"
        private const val VERSION = 1
        private const val CHECKSUM_SIZE = 8

        const val MAX_ENTRIES = 400_000
        const val MAX_AGE_MILLIS = 24 * 60 * 60 * 1000L
        const val MIN_REBUILD_INTERVAL_MILLIS = 10 * 60 * 1000L

        /** Null when the bytes are damaged, cut short or from another version. */
        fun decode(bytes: ByteArray): FileNameIndex? {
            val size = bytes.size - CHECKSUM_SIZE
            if (size <= 0) {
                return null
            }
            return try {
                val stored = DataInputStream(
                    ByteArrayInputStream(bytes, size, CHECKSUM_SIZE)
                ).readLong()
                if (stored != checksum(bytes, size)) {
                    return null
                }
                val input = DataInputStream(ByteArrayInputStream(bytes, 0, size))
                if (input.readInt() != MAGIC || input.readInt() != VERSION) {
                    return null
                }
                val root = input.readUTF()
                val builtAtMillis = input.readLong()
                val folders = List(input.readInt()) {
                    val path = input.readUTF()
                    Folder(path, List(input.readInt()) { input.readUTF() })
                }
                FileNameIndex(root, builtAtMillis, folders)
            } catch (e: IOException) {
                null
            } catch (e: IllegalArgumentException) {
                // A negative count.
                null
            }
        }

        /** The build time from the start of an index, without reading all of it. */
        fun decodeBuiltAt(input: DataInputStream): Long? =
            try {
                if (input.readInt() != MAGIC || input.readInt() != VERSION) {
                    null
                } else {
                    input.readUTF()
                    input.readLong()
                }
            } catch (e: IOException) {
                null
            }

        /**
         * Walks [root]. [list] returns null or nothing for a folder that can't be read, and must
         * not report a link to a folder as a directory. Returns null when canceled.
         */
        fun build(
            root: String,
            builtAtMillis: Long,
            list: (String) -> List<Child>?,
            isCanceled: () -> Boolean = { false },
            maxEntries: Int = MAX_ENTRIES
        ): FileNameIndex? {
            val folders = mutableListOf<Folder>()
            var count = 0
            PrioritizedSearch.search<String>(
                root, "", { it }, { directory ->
                    val children = if (isCanceled() || count >= maxEntries) {
                        emptyList()
                    } else {
                        list(directory).orEmpty().filter { isIndexable("$directory/${it.name}") }
                            .take(maxEntries - count)
                    }
                    if (children.isNotEmpty()) {
                        count += children.size
                        folders += Folder(
                            directory.removePrefix(root).removePrefix("/"), children.map { it.name }
                        )
                    }
                    children.map { child ->
                        val kind = if (child.isDirectory) {
                            PrioritizedSearch.Kind.DIRECTORY
                        } else {
                            PrioritizedSearch.Kind.FILE
                        }
                        PrioritizedSearch.Entry(child.name, kind) { "$directory/${child.name}" }
                    }
                }, { null }, SearchBatcher(0, 1000, { 0 }, {})
            )
            return if (isCanceled()) null else FileNameIndex(root, builtAtMillis, folders)
        }

        private fun isIndexable(path: String): Boolean =
            !PrivatePaths.isPrivate(path) && !HiddenPaths.isOtherAppStorage(path)

        /**
         * How long until an index should be rebuilt: 0 for now, null for not before something
         * changes. [builtAtMillis] is null when there is no usable index.
         */
        fun refreshDelayMillis(builtAtMillis: Long?, changedAtMillis: Long, nowMillis: Long): Long? {
            if (builtAtMillis == null) {
                return 0
            }
            val age = nowMillis - builtAtMillis
            return when {
                // A negative age means the clock was set back.
                age < 0 || age >= MAX_AGE_MILLIS -> 0
                changedAtMillis >= builtAtMillis ->
                    (MIN_REBUILD_INTERVAL_MILLIS - age).coerceAtLeast(0)
                else -> null
            }
        }

        private fun checksum(bytes: ByteArray, size: Int = bytes.size): Long =
            CRC32().apply { update(bytes, 0, size) }.value
    }
}
