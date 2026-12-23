/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/** What was searched for on the search page. Kept apart from the settings, and out of backups. */
object RecentSearches {
    private const val PREFERENCES_NAME = "recent_searches"
    private const val KEY_QUERIES = "queries"

    fun entries(context: Context): List<String> =
        RecentSearchList.decode(preferences(context).getString(KEY_QUERIES, null))

    fun add(context: Context, query: String) {
        val queries = RecentSearchList.add(entries(context), query)
        preferences(context).edit { putString(KEY_QUERIES, RecentSearchList.encode(queries)) }
    }

    fun clear(context: Context) {
        preferences(context).edit { remove(KEY_QUERIES) }
    }

    private fun preferences(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
}

/** The list logic on its own, so it can be tested without Android. */
object RecentSearchList {
    const val MAX_SIZE = 6

    /** Puts [query] first, once whatever its case, and drops the oldest beyond [MAX_SIZE]. */
    fun add(current: List<String>, query: String): List<String> {
        val added = query.replace('\n', ' ').trim()
        if (added.isEmpty()) {
            return current
        }
        return (listOf(added) + current.filterNot { it.equals(added, ignoreCase = true) })
            .take(MAX_SIZE)
    }

    fun encode(queries: List<String>): String = queries.joinToString("\n")

    fun decode(value: String?): List<String> =
        value?.split('\n')?.filter { it.isNotEmpty() }.orEmpty()
}
