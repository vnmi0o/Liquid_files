/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.provider.common

import me.zhanghai.android.files.provider.common.PrioritizedSearch.Entry
import me.zhanghai.android.files.provider.common.PrioritizedSearch.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.InterruptedIOException

class PrioritizedSearchTest {
    private val root = "/storage/emulated/0"

    private fun search(
        tree: Map<String, List<Pair<String, Kind>>>,
        query: String,
        links: Map<String, String> = emptyMap()
    ): List<String> {
        val found = mutableListOf<String>()
        fun resolve(path: String): String {
            var resolved = ""
            for (name in path.removePrefix("/").split('/')) {
                resolved = "$resolved/$name"
                resolved = links[resolved] ?: resolved
            }
            return resolved
        }
        PrioritizedSearch.search(
            root, query, { it },
            { directory ->
                tree[resolve(directory)].orEmpty().map { (name, kind) ->
                    Entry(name, kind) { "$directory/$name" }
                }
            },
            { resolve(it) },
            SearchBatcher(0L, 100, { 0L }) { found += it }
        )
        return found
    }

    @Test
    fun likelyFoldersComeFirstAndAppFoldersLast() {
        val tree = mapOf(
            root to listOf(
                "Android" to Kind.DIRECTORY,
                ".thumbnails" to Kind.DIRECTORY,
                "Zeta" to Kind.DIRECTORY,
                "Download" to Kind.DIRECTORY
            ),
            "$root/Android" to listOf("hit-app" to Kind.FILE),
            "$root/.thumbnails" to listOf("hit-hidden" to Kind.FILE),
            "$root/Zeta" to listOf("hit-other" to Kind.FILE),
            "$root/Download" to listOf("deep" to Kind.DIRECTORY, "hit-1" to Kind.FILE),
            "$root/Download/deep" to listOf("hit-2" to Kind.FILE)
        )

        assertEquals(
            listOf(
                "$root/Download/hit-1",
                "$root/Download/deep/hit-2",
                "$root/Zeta/hit-other",
                "$root/.thumbnails/hit-hidden",
                "$root/Android/hit-app"
            ),
            search(tree, "HIT")
        )
    }

    @Test
    fun matchingFoldersAreReportedAndEntered() {
        val tree = mapOf(
            root to listOf("photos" to Kind.DIRECTORY),
            "$root/photos" to listOf("photo.jpg" to Kind.FILE, "note" to Kind.FILE)
        )

        assertEquals(listOf("$root/photos", "$root/photos/photo.jpg"), search(tree, "photo"))
    }

    @Test
    fun aTrailingSpaceFromTheKeyboardStillFindsTheFolder() {
        val tree = mapOf(root to listOf("study material" to Kind.DIRECTORY))

        assertEquals(listOf("$root/study material"), search(tree, "Study material "))
    }

    @Test
    fun linksBackUpAreReportedButNotEntered() {
        val tree = mapOf(
            root to listOf("a" to Kind.DIRECTORY, "b" to Kind.DIRECTORY),
            "$root/a" to listOf("to-b" to Kind.DIRECTORY_LINK, "x" to Kind.FILE),
            "$root/b" to listOf("to-a" to Kind.DIRECTORY_LINK)
        )
        val links = mapOf("$root/a/to-b" to "$root/b", "$root/b/to-a" to "$root/a")

        assertEquals(
            listOf("$root/a/to-b", "$root/b/to-a", "$root/a/to-b/to-a", "$root/b/to-a/to-b"),
            search(tree, "to-", links)
        )
    }

    @Test
    fun anInterruptStopsTheSearch() {
        Thread.currentThread().interrupt()

        assertThrows(InterruptedIOException::class.java) { search(emptyMap(), "x") }
    }

    @Test
    fun theFirstBatchGoesAtOnceAndLaterOnesAfterTheInterval() {
        var now = 0L
        val batches = mutableListOf<List<Int>>()
        val batcher = SearchBatcher<Int>(500, 3, { now }) { batches += it }

        batcher.poll()
        batcher.add(1)
        batcher.poll()
        batcher.add(2)
        now = 499
        batcher.poll()
        now = 500
        batcher.poll()
        batcher.add(3)
        batcher.add(4)
        batcher.add(5)
        batcher.add(6)
        batcher.flush()

        assertEquals(listOf(listOf(1), listOf(2), listOf(3, 4, 5), listOf(6)), batches)
    }
}
