/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import me.zhanghai.android.files.provider.common.SearchPriority

/**
 * Search results in the order they arrived. Provisional ones come from an index and count only once
 * the walk has found them too. All of them must be added before the walk starts. Several walks may
 * cover the same folders.
 */
class SearchResults<T> {
    private val items = mutableListOf<T>()
    private val unconfirmed = mutableMapOf<Any, Int>()
    private val found = mutableSetOf<Any>()

    fun addProvisional(key: Any, item: T) {
        if (key !in unconfirmed) {
            unconfirmed[key] = items.size
            items += item
        }
    }

    /** True if [key] is already listed, so it needs no adding. */
    fun confirm(key: Any): Boolean {
        val isNew = found.add(key)
        return unconfirmed.remove(key) != null || !isNew
    }

    fun add(item: T) {
        items += item
    }

    /** Everything listed so far. */
    fun snapshot(): List<T> = items.toList()

    /** The results once the walk is complete. */
    fun confirmed(): List<T> {
        if (unconfirmed.isEmpty()) {
            return items.toList()
        }
        val stale = unconfirmed.values.toHashSet()
        return items.filterIndexed { index, _ -> index !in stale }
    }
}

object SearchCandidates {
    /** The paths below [directory], each once, likely folders first and shallow before deep. */
    fun order(paths: List<String>, directory: String): List<String> {
        val prefix = directory.trimEnd('/') + "/"
        return paths.asSequence()
            .filter { it.length > prefix.length && it.startsWith(prefix) }
            .distinct()
            .map { Candidate(it, directory.trimEnd('/'), it.substring(prefix.length).split('/')) }
            .sortedWith(compareBy<Candidate>({ it.rank }, { it.depth }, { it.path }))
            .map { it.path }
            .toList()
    }

    private class Candidate(val path: String, directory: String, names: List<String>) {
        val depth = names.size
        val rank: Int

        init {
            var rank = SearchPriority.NORMAL
            var parent = directory
            // The last name is the result itself; only the folders above it decide when it is met.
            for (name in names.dropLast(1)) {
                rank = SearchPriority.childRank(rank, parent, name)
                parent = "$parent/$name"
            }
            this.rank = rank
        }
    }
}
