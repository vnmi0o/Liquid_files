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
        ENCRYPTED, OVERLAPS, NO_DIRECTORY, BAD_IGNORES,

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

/** Blocks until the folder is at [path] or back where it was. The files stay where they are. */
fun SyncClient.moveFolder(folderId: String, path: String) {
    if (!File(path).isDirectory) {
        throw SyncMoveException(SyncMoveException.Reason.NO_DIRECTORY)
    }
    val home = home()
    SyncFolderMover({ method, resource, body ->
        request(method, resource, body, MOVE_TIMEOUT_MILLIS)
    }).move(folderId, path) { SyncPlaces.overlapping(it, path, home) }
}

private fun SyncClient.home(): String = JSONObject(get("system/status")).optString("tilde")

private const val MOVE_TIMEOUT_MILLIS = 60 * 1000

/**
 * Removes a folder and adds it again somewhere else. Changing its path instead would keep the old
 * index, and everything missing in the new place would be deleted on the other devices. For the
 * same reason it is never added while it is still there, as that would replace it.
 */
internal class SyncFolderMover(
    private val request: (method: String, resource: String, body: String?) -> String,
    private val wait: () -> Unit = { Thread.sleep(RETRY_MILLIS) }
) {
    fun move(id: String, path: String, findOverlapping: (List<SyncFolder>) -> SyncFolder?) {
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

        try {
            remove(id, resource)
            request("POST", "config/folders", movedFolder(original, path))
            // An empty list would delete the .stignore of the new place.
            if (patterns.isNotEmpty()) {
                val body = JSONObject().put("ignore", JSONArray(patterns)).toString()
                errorOf(JSONObject(request("POST", ignoresResource, body)))?.let {
                    throw SyncException(SyncException.Kind.FAILED, it)
                }
            }
        } catch (e: Exception) {
            restore(id, resource, original, folder.optString("path"))
            throw SyncMoveException(SyncMoveException.Reason.RESTORED, e.message, e)
        }

        if (!folder.optBoolean("paused")) {
            val resumed = JSONObject().put("paused", false).toString()
            retry(SyncMoveException.Reason.STILL_PAUSED) { request("PATCH", resource, resumed) }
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

        /** Everything stays, such as versions and the passwords of encrypted devices. */
        fun movedFolder(folderJson: String, path: String): String =
            JSONObject(folderJson).put("path", path).put("paused", true).toString()
    }
}
