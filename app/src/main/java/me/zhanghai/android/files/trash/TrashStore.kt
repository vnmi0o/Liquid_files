/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.trash

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Random

/** [originalPath] is relative to [volume], or null when it is not known any more. */
data class TrashEntry(
    val volume: File,
    val id: String,
    val name: String,
    val originalPath: String?,
    val deletedMillis: Long,
    val isDirectory: Boolean,
    val size: Long
)

/**
 * The Trash of one storage volume, all of it on that volume:
 *
 *     .LiquidFilesTrash/<id>/info          where the item came from, and when
 *     .LiquidFilesTrash/<id>/files/<name>  the item itself, moved here by a rename
 *
 * The info is on disk before the item moves, and goes only after the item has left, so whenever
 * the process dies the item is either at its old place or listed here. Items are only ever renamed,
 * never copied, and none is deleted except by [delete].
 */
class TrashStore(
    private val volume: File,
    private val rename: (File, File) -> Boolean = { source, target -> source.renameTo(target) }
) {
    private val trashDirectory = File(volume, TrashPaths.DIRECTORY)

    /** [file] must be a real path below [volume]. When this throws, it is still where it was. */
    @Throws(IOException::class)
    fun trash(file: File, nowMillis: Long) {
        val path = file.relativeToOrNull(volume)?.invariantSeparatorsPath
        if (path == null || !TrashPaths.isTrashable(path)) {
            throw IOException("Cannot be moved to Trash: $file")
        }
        val info = TrashInfo(path, nowMillis)
        val text = TrashInfoCodec.encode(info)
        if (TrashInfoCodec.decode(text) != info) {
            throw IOException("Path cannot be remembered: $file")
        }
        synchronized(LOCK) {
            createTrashDirectory()
            val entry = createEntry(nowMillis)
            try {
                moveIntoEntry(file, entry, text)
            } catch (e: IOException) {
                removeIfEmpty(entry)
                throw e
            }
        }
    }

    @Throws(IOException::class)
    private fun moveIntoEntry(file: File, entry: File, info: String) {
        FileOutputStream(File(entry, INFO)).use {
            it.write(info.toByteArray())
            it.fd.sync()
        }
        val files = File(entry, FILES)
        if (!files.mkdir()) {
            throw IOException("Cannot create $files")
        }
        if (!rename(file, File(files, file.name))) {
            throw IOException("Cannot move to Trash: $file")
        }
    }

    /** Newest first. */
    fun list(): List<TrashEntry> {
        val result = mutableListOf<TrashEntry>()
        synchronized(LOCK) {
            for (entry in trashDirectory.listFiles().orEmpty()) {
                val idMillis = ID_REGEX.matchEntire(entry.name)?.groupValues?.get(1)?.toLongOrNull()
                if (idMillis != null && entry.isDirectory) {
                    listEntry(entry, idMillis, result)
                }
            }
        }
        return result.sortedByDescending { it.deletedMillis }
    }

    private fun listEntry(entry: File, idMillis: Long, result: MutableList<TrashEntry>) {
        val files = File(entry, FILES).listFiles().orEmpty()
        if (files.isEmpty()) {
            // Left behind by a move that never happened, or by a restore that did.
            removeIfEmpty(entry)
            return
        }
        val info = readInfo(entry)
        for (file in files) {
            val isDirectory = file.isDirectory
            result += TrashEntry(
                volume, entry.name, file.name, info?.originalPath, info?.deletedMillis ?: idMillis,
                isDirectory, if (isDirectory) 0 else file.length()
            )
        }
    }

    /**
     * Puts [entry] back and returns where it is now. A name that is taken gets a number, a missing
     * folder is created again, and an item whose folder is unknown goes to [RESTORED_DIRECTORY].
     * When this throws, the item is still in the Trash.
     */
    @Throws(IOException::class)
    fun restore(entry: TrashEntry): File =
        synchronized(LOCK) {
            val source = fileOf(entry)
            if (!source.exists()) {
                throw IOException("Not in Trash: $source")
            }
            val target = moveWithoutOverwriting(source, restoreDirectory(entry), entry.name)
            removeIfEmpty(File(trashDirectory, entry.id))
            removeTrashDirectoryIfEmpty()
            target
        }

    /** Deletes [entry] for good. False when some of it is left, which then stays listed. */
    fun delete(entry: TrashEntry): Boolean =
        synchronized(LOCK) {
            val file = fileOf(entry)
            deleteRecursively(file)
            val isGone = !file.exists()
            if (isGone) {
                removeIfEmpty(File(trashDirectory, entry.id))
                removeTrashDirectoryIfEmpty()
            }
            isGone
        }

    private fun fileOf(entry: TrashEntry): File {
        require(
            ID_REGEX.matches(entry.id) && entry.name.isNotEmpty() && '/' !in entry.name &&
                entry.name != "." && entry.name != ".."
        )
        return File(File(File(trashDirectory, entry.id), FILES), entry.name)
    }

    @Throws(IOException::class)
    private fun createTrashDirectory() {
        if (!trashDirectory.isDirectory && !trashDirectory.mkdir()) {
            throw IOException("Cannot create $trashDirectory")
        }
        try {
            // Keeps the items out of galleries and music players.
            File(trashDirectory, NO_MEDIA).createNewFile()
        } catch (ignored: IOException) {
        }
    }

    @Throws(IOException::class)
    private fun createEntry(nowMillis: Long): File {
        for (attempt in 0 until MAX_ATTEMPTS) {
            val entry =
                File(trashDirectory, "$nowMillis-${Integer.toHexString(random.nextInt())}")
            // Only succeeds for a folder that did not exist, so entries are never shared.
            if (entry.mkdir()) {
                return entry
            }
            if (!entry.exists()) {
                break
            }
        }
        throw IOException("Cannot create an entry in $trashDirectory")
    }

    private fun readInfo(entry: File): TrashInfo? =
        try {
            val file = File(entry, INFO)
            if (file.length() <= MAX_INFO_BYTES) TrashInfoCodec.decode(file.readText()) else null
        } catch (e: IOException) {
            null
        }

    @Throws(IOException::class)
    private fun restoreDirectory(entry: TrashEntry): File {
        val original = entry.originalPath?.takeIf { TrashPaths.isSafe(it) }
            ?.let { File(volume, it).parentFile }
        for (directory in listOfNotNull(original, File(volume, RESTORED_DIRECTORY))) {
            if (directory.isDirectory || directory.mkdirs() || directory.isDirectory) {
                return directory
            }
        }
        throw IOException("No folder to restore to")
    }

    @Throws(IOException::class)
    private fun moveWithoutOverwriting(source: File, directory: File, name: String): File {
        val isDirectory = source.isDirectory
        for (number in 0 until MAX_ATTEMPTS) {
            val target = File(directory, TrashPaths.numberedName(name, number, isDirectory))
            if (target.exists()) {
                continue
            }
            if (isDirectory) {
                // A folder can never replace a file, or a folder that has anything in it.
                if (rename(source, target)) {
                    return target
                }
                if (target.exists()) {
                    continue
                }
                throw IOException("Cannot restore $source to $target")
            }
            // Renaming a file replaces its target, so claim the name first: creating it fails if
            // anything appeared there, and what gets replaced is our own empty file.
            if (!target.createNewFile()) {
                continue
            }
            if (rename(source, target)) {
                return target
            }
            if (source.exists() && target.length() == 0L) {
                target.delete()
            }
            throw IOException("Cannot restore $source to $target")
        }
        throw IOException("No free name for $name in $directory")
    }

    /** Never touches an entry that still holds an item: folders are only removed when empty. */
    private fun removeIfEmpty(entry: File) {
        val files = File(entry, FILES)
        files.delete()
        if (!files.exists()) {
            File(entry, INFO).delete()
            entry.delete()
        }
    }

    private fun removeTrashDirectoryIfEmpty() {
        val names = trashDirectory.list() ?: return
        if (names.all { it == NO_MEDIA }) {
            File(trashDirectory, NO_MEDIA).delete()
            trashDirectory.delete()
        }
    }

    private fun deleteRecursively(file: File) {
        if (file.isDirectory && !isSymbolicLink(file)) {
            for (child in file.listFiles().orEmpty()) {
                deleteRecursively(child)
            }
        }
        file.delete()
    }

    /** When in doubt, true: a link is removed itself, what it points to is never entered. */
    private fun isSymbolicLink(file: File): Boolean =
        try {
            val real = File(file.absoluteFile.parentFile!!.canonicalFile, file.name)
            real.canonicalFile != real
        } catch (e: IOException) {
            true
        }

    companion object {
        const val RESTORED_DIRECTORY = "Restored from Trash"

        private const val INFO = "info"
        private const val FILES = "files"
        private const val NO_MEDIA = ".nomedia"
        private const val MAX_INFO_BYTES = 64 * 1024
        private const val MAX_ATTEMPTS = 10_000

        private val ID_REGEX = Regex("(\\d+)-[0-9a-f]+")

        // One lock for all volumes; every operation on an item is complete before the next one.
        private val LOCK = Any()

        private val random = Random()

        fun existsOn(volume: File): Boolean = File(volume, TrashPaths.DIRECTORY).isDirectory
    }
}
