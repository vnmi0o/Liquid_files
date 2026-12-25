/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.sync

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException

class SyncMoveException(val reason: Reason, message: String? = null, cause: Throwable? = null) :
    SyncException(Kind.FAILED, message, cause) {
    enum class Reason {
        /** Refused; nothing was changed. */
        ENCRYPTED, OVERLAPS, NO_DIRECTORY, BAD_IGNORES, ROOT,

        /** A file in the new place differs from the one to be copied there; nothing changed. */
        CONFLICT, NO_SPACE,

        /** It did not work, and the folder is as it was. */
        RESTORED,

        /** It moved, but is still paused. */
        STILL_PAUSED,

        /** It could not even be put back. */
        LOST
    }
}

/** What to say before a folder is moved to [path]. */
class SyncPlaceCheck(
    val path: String,
    /** A synced folder that is there, inside or around it. */
    val overlapping: SyncFolder?,
    val hasContent: Boolean,
    val isUpToDate: Boolean,
    /** Without the old place, its ignore patterns cannot be read. */
    val isOldPlaceMissing: Boolean
)

object SyncPlaces {
    /** Syncthing takes ~ for its own home directory. */
    fun expand(path: String, home: String): String =
        if (path == "~" || path.startsWith("~/")) {
            home.trimEnd('/') + path.substring(1)
        } else {
            path
        }

    /** Paths are also compared as [resolve] gives them, as links lead to the same files. */
    fun overlapping(
        folders: List<SyncFolder>,
        path: String,
        home: String,
        resolve: (String) -> String = ::canonicalPath
    ): SyncFolder? {
        val places = setOf(path, resolve(path))
        return folders.find { folder ->
            val expanded = expand(folder.path, home)
            setOf(expanded, resolve(expanded)).any { other ->
                places.any { SyncPaths.overlaps(it, other) }
            }
        }
    }

    private fun canonicalPath(path: String): String =
        try {
            File(path).canonicalPath
        } catch (e: IOException) {
            path
        }

    /**
     * Copies what is in [from] into [to], keeping the times of the files. Nothing is written over:
     * all is checked before the first file is copied.
     */
    fun copyFiles(from: File, to: File, freeSpace: (File) -> Long = File::getUsableSpace) {
        val missing = mutableListOf<Pair<File, File>>()
        var bytes = 0L
        for (source in from.walkTopDown()) {
            if (source == from) {
                continue
            }
            val target = File(to, source.toRelativeString(from))
            if (!target.exists()) {
                missing += source to target
                bytes += if (source.isFile) source.length() else 0
            } else if (source.isDirectory != target.isDirectory ||
                (source.isFile && !hasSameContent(source, target))) {
                throw SyncMoveException(
                    SyncMoveException.Reason.CONFLICT, source.toRelativeString(from)
                )
            }
        }
        if (bytes > freeSpace(to)) {
            throw SyncMoveException(SyncMoveException.Reason.NO_SPACE)
        }
        for ((source, target) in missing) {
            if (source.isDirectory) {
                if (!target.isDirectory && !target.mkdirs()) {
                    throw IOException(target.path)
                }
            } else {
                source.copyTo(target)
                target.setLastModified(source.lastModified())
            }
        }
    }

    private fun hasSameContent(first: File, second: File): Boolean {
        if (first.length() != second.length()) {
            return false
        }
        first.inputStream().buffered().use { firstStream ->
            second.inputStream().buffered().use { secondStream ->
                while (true) {
                    val byte = firstStream.read()
                    if (byte != secondStream.read()) {
                        return false
                    }
                    if (byte == -1) {
                        return true
                    }
                }
            }
        }
    }

    /** Also true if it cannot be told. */
    fun hasContent(path: String): Boolean {
        val file = File(path)
        return file.exists() && file.list()?.isEmpty() != true
    }
}

fun SyncClient.checkPlace(folderId: String, path: String): SyncPlaceCheck {
    val folders = SyncParser.folders(get("config/folders"))
    val folder = folders.find { it.id == folderId }
        ?: throw SyncException(SyncException.Kind.FAILED, folderId)
    val home = home()
    return SyncPlaceCheck(
        path,
        SyncPlaces.overlapping(folders, path, home),
        SyncPlaces.hasContent(path),
        SyncParser.folderState(folder, folderStatus(folderId)) == SyncFolderState.UP_TO_DATE,
        File(SyncPlaces.expand(folder.path, home)).list() == null
    )
}

/**
 * Blocks until the folder is at [path] or back where it was. The old files stay where they are;
 * with [copy] they are copied to the new place first, while the folder is paused.
 */
fun SyncClient.moveFolder(
    folderId: String,
    path: String,
    copy: Boolean,
    journal: SyncMoveJournal
) {
    if (!File(path).isDirectory) {
        throw SyncMoveException(SyncMoveException.Reason.NO_DIRECTORY)
    }
    val home = home()
    if (SyncPaths.isRoot(path, home)) {
        throw SyncMoveException(SyncMoveException.Reason.ROOT)
    }
    val mover = mover(journal)
    val overlapping = { folders: List<SyncFolder> -> SyncPlaces.overlapping(folders, path, home) }
    if (!copy) {
        mover.move(folderId, path, findOverlapping = overlapping)
        return
    }
    val folders = SyncParser.folders(get("config/folders"))
    val folder = folders.find { it.id == folderId }
        ?: throw SyncException(SyncException.Kind.FAILED, folderId)
    overlapping(folders)?.let {
        throw SyncMoveException(SyncMoveException.Reason.OVERLAPS, it.name)
    }
    if (!folder.paused) {
        setFolderPaused(folderId, true)
    }
    try {
        SyncPlaces.copyFiles(File(SyncPlaces.expand(folder.path, home)), File(path))
        mover.move(folderId, path, folder.paused, overlapping)
    } catch (e: Exception) {
        // A move that was lost or left paused says so itself.
        val reason = (e as? SyncMoveException)?.reason
        if (!folder.paused && reason != SyncMoveException.Reason.LOST &&
            reason != SyncMoveException.Reason.STILL_PAUSED) {
            try {
                setFolderPaused(folderId, false)
            } catch (resume: SyncException) {
                e.addSuppressed(resume)
            }
        }
        throw e
    }
}

/** Puts right a folder that a move left removed or half done, as the app was closed then. */
fun SyncClient.finishMove(journal: SyncMoveJournal) {
    if (journal.read() != null) {
        mover(journal).finishPending()
    }
}

private fun SyncClient.mover(journal: SyncMoveJournal): SyncFolderMover =
    SyncFolderMover(
        { method, resource, body -> request(method, resource, body, MOVE_TIMEOUT_MILLIS) },
        journal = journal,
        serverId = JSONObject(get("system/status")).getString("myID")
    )

private fun SyncClient.home(): String = JSONObject(get("system/status")).optString("tilde")

private const val MOVE_TIMEOUT_MILLIS = 60 * 1000

/**
 * Removes a folder and adds it again somewhere else. Changing its path instead would keep the old
 * index, and everything missing in the new place would be deleted on the other devices. For the
 * same reason it is never added while it is still there, as that would replace it.
 */
internal class SyncFolderMover(
    private val request: (method: String, resource: String, body: String?) -> String,
    private val wait: () -> Unit = { Thread.sleep(RETRY_MILLIS) },
    private val journal: SyncMoveJournal? = null,
    private val serverId: String = ""
) {
    /** Waits for a move that is still going on, and does what a broken off one left to do. */
    fun finishPending() {
        synchronized(LOCK) {
            val entry = journal?.read() ?: return
            // Another Syncthing's folder waits for that one.
            if (entry.serverId != serverId) {
                return
            }
            val original = JSONObject(entry.folder)
            val id = original.getString("id")
            val current = find(id)
            if (current == null) {
                request("POST", "config/folders", entry.folder)
            } else if (current.path == entry.path) {
                sendIgnores(id, entry.ignores)
                if (current.paused && !original.optBoolean("paused")) {
                    val resumed = JSONObject().put("paused", false).toString()
                    request("PATCH", "config/folders/${SyncClient.encode(id)}", resumed)
                }
            }
            journal.clear()
        }
    }

    fun move(
        id: String,
        path: String,
        /** Whether it is to stay paused, if it was paused only for this move. */
        stayPaused: Boolean? = null,
        findOverlapping: (List<SyncFolder>) -> SyncFolder?
    ) = synchronized(LOCK) {
        finishPending()
        val resource = "config/folders/${SyncClient.encode(id)}"
        val ignoresResource = "db/ignores?folder=${SyncClient.encode(id)}"
        val original = request("GET", resource, null)
        val folder = JSONObject(original)
        if (SyncSettings.isEncrypted(folder)) {
            throw SyncMoveException(SyncMoveException.Reason.ENCRYPTED)
        }
        val ignores = JSONObject(request("GET", ignoresResource, null))
        errorOf(ignores)?.let {
            throw SyncMoveException(SyncMoveException.Reason.BAD_IGNORES, it)
        }
        val patterns = SyncSettings.strings(ignores, "ignore")
        findOverlapping(folders())?.let {
            throw SyncMoveException(SyncMoveException.Reason.OVERLAPS, it.name)
        }

        val isToStayPaused = stayPaused ?: folder.optBoolean("paused")
        val wanted = JSONObject(original).put("paused", isToStayPaused).toString()
        journal?.write(SyncMoveJournal.Entry(serverId, path, wanted, patterns))
        try {
            remove(id, resource)
            request("POST", "config/folders", movedFolder(original, path))
            sendIgnores(id, patterns)
        } catch (e: Exception) {
            // Throws if it cannot, and the folder then stays on disk for later.
            restore(id, resource, original, folder.optString("path"))
            journal?.clear()
            throw SyncMoveException(SyncMoveException.Reason.RESTORED, e.message, e)
        }

        try {
            if (!isToStayPaused) {
                val resumed = JSONObject().put("paused", false).toString()
                retry(SyncMoveException.Reason.STILL_PAUSED) {
                    request("PATCH", resource, resumed)
                }
            }
        } finally {
            journal?.clear()
        }
    }

    private fun sendIgnores(id: String, patterns: List<String>) {
        // An empty list would delete the .stignore of the new place.
        if (patterns.isEmpty()) {
            return
        }
        val body = JSONObject().put("ignore", JSONArray(patterns)).toString()
        val resource = "db/ignores?folder=${SyncClient.encode(id)}"
        errorOf(JSONObject(request("POST", resource, body)))?.let {
            throw SyncException(SyncException.Kind.FAILED, it)
        }
    }

    /** More than once if needed, as another device's offer can be accepted automatically. */
    private fun remove(id: String, resource: String) {
        repeat(REMOVE_TRIES) {
            request("DELETE", resource, null)
            if (find(id) == null) {
                return
            }
        }
        throw SyncException(SyncException.Kind.FAILED, id)
    }

    private fun restore(id: String, resource: String, original: String, path: String) {
        retry(SyncMoveException.Reason.LOST) {
            val current = find(id)
            // An answer that got lost can still have been followed.
            if (current?.path != path) {
                if (current != null) {
                    remove(id, resource)
                }
                request("POST", "config/folders", original)
            }
        }
    }

    /** Long enough for Syncthing to restart. */
    private fun retry(reason: SyncMoveException.Reason, action: () -> Unit) {
        var tries = 0
        while (true) {
            try {
                return action()
            } catch (e: Exception) {
                if (e !is SyncException && e !is JSONException) {
                    throw e
                }
                if (++tries == RETRIES) {
                    throw SyncMoveException(reason, e.message, e)
                }
            }
            wait()
        }
    }

    private fun find(id: String): SyncFolder? = folders().find { it.id == id }

    private fun folders(): List<SyncFolder> =
        SyncParser.folders(request("GET", "config/folders", null))

    private fun errorOf(ignores: JSONObject): String? =
        if (ignores.isNull("error")) null else ignores.optString("error").ifEmpty { null }

    internal companion object {
        private const val REMOVE_TRIES = 3
        const val RETRIES = 20
        private const val RETRY_MILLIS = 2000L

        /** One for all, as two screens can each have their own client. */
        private val LOCK = Any()

        /** Everything stays, such as versions and the passwords of encrypted devices. */
        fun movedFolder(folderJson: String, path: String): String =
            JSONObject(folderJson).put("path", path).put("paused", true).toString()
    }
}
