/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.provider.common

import java.io.InterruptedIOException
import java.util.PriorityQueue

/** Which folders a search looks into first. Lower is sooner. */
object SearchPriority {
    const val LIKELY = 0
    const val NORMAL = 1
    const val HIDDEN = 2
    const val APP_DATA = 3

    private val likelyNames =
        setOf("Download", "Documents", "DCIM", "Pictures", "Movies", "Music")

    private val volumeRoot = Regex("/sdcard|/storage/emulated/\\d+|/storage/(?!emulated$|self$)[^/]+")

    fun childRank(parentRank: Int, parentPath: String, name: String): Int =
        when {
            name.startsWith(".") -> maxOf(parentRank, HIDDEN)
            !volumeRoot.matches(parentPath) -> parentRank
            name == "Android" -> APP_DATA
            name in likelyNames -> LIKELY
            else -> NORMAL
        }
}

/** Hands items on in batches: the first at once, later ones [intervalMillis] apart. */
class SearchBatcher<T>(
    private val intervalMillis: Long,
    private val maxSize: Int,
    private val clockMillis: () -> Long,
    private val listener: (List<T>) -> Unit
) {
    private val pending = mutableListOf<T>()
    private var lastMillis: Long? = null

    fun add(item: T) {
        pending += item
        if (pending.size >= maxSize) {
            flush()
        }
    }

    fun poll() {
        val lastMillis = lastMillis
        if (lastMillis == null || clockMillis() - lastMillis >= intervalMillis) {
            flush()
        }
    }

    fun flush() {
        if (pending.isEmpty()) {
            return
        }
        listener(pending.toList())
        pending.clear()
        lastMillis = clockMillis()
    }
}

/** Name search over a tree, likely folders first and shallow ones before deep ones. */
object PrioritizedSearch {
    enum class Kind { FILE, DIRECTORY, DIRECTORY_LINK }

    class Entry<T>(val name: String, val kind: Kind, resolve: () -> T) {
        val path: T by lazy(LazyThreadSafetyMode.NONE, resolve)
    }

    /**
     * [list] must not throw for unreadable directories. [identity] tells whether two directories are
     * the same one, so that links leading back up are reported but not entered.
     */
    @Throws(InterruptedIOException::class)
    fun <T> search(
        root: T,
        query: String,
        pathString: (T) -> String,
        list: (T) -> List<Entry<T>>,
        identity: (T) -> Any?,
        batcher: SearchBatcher<T>
    ) {
        val nameQuery = NameQuery(query)
        val queue = PriorityQueue(
            11, compareBy<Node<T>>({ it.rank }, { it.depth }, { it.order })
        )
        queue.add(Node(root, SearchPriority.NORMAL, 0, 0, null))
        var order = 0L
        while (true) {
            val node = queue.poll() ?: break
            throwIfInterrupted()
            val entries = list(node.directory)
            throwIfInterrupted()
            val parentPath = pathString(node.directory)
            for (entry in entries) {
                if (nameQuery.matches(entry.name)) {
                    batcher.add(entry.path)
                }
                if (entry.kind == Kind.FILE ||
                    entry.kind == Kind.DIRECTORY_LINK && isLoop(node, entry.path, identity)) {
                    continue
                }
                val rank = SearchPriority.childRank(node.rank, parentPath, entry.name)
                queue.add(Node(entry.path, rank, node.depth + 1, ++order, node))
            }
            batcher.poll()
        }
        batcher.flush()
    }

    private fun <T> isLoop(parent: Node<T>, target: T, identity: (T) -> Any?): Boolean {
        val targetIdentity = identity(target) ?: return false
        var node: Node<T>? = parent
        while (node != null) {
            if (node.identity(identity) == targetIdentity) {
                return true
            }
            node = node.parent
        }
        return false
    }

    @Throws(InterruptedIOException::class)
    private fun throwIfInterrupted() {
        if (Thread.interrupted()) {
            throw InterruptedIOException()
        }
    }

    private class Node<T>(
        val directory: T,
        val rank: Int,
        val depth: Int,
        val order: Long,
        val parent: Node<T>?
    ) {
        private var cachedIdentity: Any? = null

        fun identity(identity: (T) -> Any?): Any? =
            cachedIdentity ?: identity(directory).also { cachedIdentity = it }
    }
}
