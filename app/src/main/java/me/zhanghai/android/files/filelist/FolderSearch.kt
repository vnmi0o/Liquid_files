/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import me.zhanghai.android.files.home.HiddenPaths
import me.zhanghai.android.files.home.PrivatePaths

/** Finding folders for the Go to dialog. */
object FolderSearch {
    private const val MAX_DEPTH = 8
    private const val MAX_FOLDERS = 30_000
    private const val PUBLISH_EVERY = 500
    private const val WORD_SEPARATORS = " _-.("

    fun isSuggestible(path: String, showHidden: Boolean): Boolean =
        !PrivatePaths.isPrivate(path) && !HiddenPaths.isOtherAppStorage(path) &&
            (showHidden || !HiddenPaths.isHidden(path))

    /**
     * Walks the folders below [root], shallow ones first, reporting everything found so far to
     * [onFound] from time to time. Skipped folders are not entered either.
     */
    fun walk(
        root: String,
        showHidden: Boolean,
        childFolders: (String) -> List<String>,
        isActive: () -> Boolean,
        onFound: (List<String>) -> Unit
    ) {
        val found = mutableListOf<String>()
        var published = 0
        var level = listOf(root)
        var depth = 0
        while (level.isNotEmpty() && depth < MAX_DEPTH && found.size < MAX_FOLDERS) {
            val next = mutableListOf<String>()
            for (folder in level) {
                if (!isActive() || found.size >= MAX_FOLDERS) {
                    break
                }
                for (child in childFolders(folder)) {
                    if (isSuggestible(child, showHidden)) {
                        next += child
                        found += child
                    }
                }
                if (found.size - published >= PUBLISH_EVERY) {
                    published = found.size
                    onFound(found.toList())
                }
            }
            published = found.size
            onFound(found.toList())
            level = next
            ++depth
        }
    }

    /**
     * Folders matching a typed name, best first: the whole name, its beginning, the beginning of a
     * word in it, then anywhere. A query with a slash is matched against the path below [root].
     */
    fun match(folders: List<String>, root: String, query: String, limit: Int): List<String> {
        val wanted = query.trim().trim('/')
        if (wanted.isEmpty()) {
            return emptyList()
        }
        val matches = mutableListOf<Match>()
        for (path in folders) {
            val name = path.substringAfterLast('/')
            val rank = if ('/' in wanted) {
                if (path.removePrefix(root).contains(wanted, ignoreCase = true)) 0 else null
            } else {
                rank(name, wanted)
            }
            if (rank != null) {
                matches += Match(path, name, rank, path.count { it == '/' })
            }
        }
        return matches
            .sortedWith(
                compareBy<Match> { it.rank }.thenBy { it.depth }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }.thenBy { it.path }
            )
            .take(limit)
            .map { it.path }
    }

    /** The folder to list, and the start of the name being typed, for a typed absolute path. */
    fun splitPath(query: String): Pair<String, String> =
        query.substringBeforeLast('/').ifEmpty { "/" } to query.substringAfterLast('/')

    /** The [children] whose name starts with [prefix], then those merely containing it. */
    fun matchChildren(children: List<String>, prefix: String, limit: Int): List<String> =
        children
            .filter { it.substringAfterLast('/').contains(prefix, ignoreCase = true) }
            .sortedWith(
                compareBy<String> {
                    !it.substringAfterLast('/').startsWith(prefix, ignoreCase = true)
                }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.substringAfterLast('/') }
            )
            .take(limit)

    private fun rank(name: String, wanted: String): Int? {
        var index = name.indexOf(wanted, ignoreCase = true)
        if (index < 0) {
            return null
        }
        if (index == 0) {
            return if (name.length == wanted.length) 0 else 1
        }
        while (index > 0) {
            if (name[index - 1] in WORD_SEPARATORS) {
                return 2
            }
            index = name.indexOf(wanted, index + 1, ignoreCase = true)
        }
        return 3
    }

    private class Match(val path: String, val name: String, val rank: Int, val depth: Int)
}
