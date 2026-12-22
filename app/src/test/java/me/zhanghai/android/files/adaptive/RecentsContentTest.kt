/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.adaptive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecentsContentTest {
    private fun file(path: String, time: Long, owner: String? = null) =
        RecentEntry(path, false, time, owner)

    private fun paths(state: RecentsState) = state.entries.map { it.path }

    private val screenshot = file("/shot.png", 40, "com.android.systemui")
    private val saved = file("/saved.pdf", 30, "com.android.externalstorage")
    private val photo = file("/photo.jpg", 20, "com.example.camera")
    private val folder = RecentEntry("/folder", true, 10)

    private val data = RecentsData(
        files = listOf(screenshot, saved, photo),
        folders = listOf(folder),
        choices = RecentsContent.choices(listOf(screenshot, saved, photo)) { it }
    )

    @Test
    fun systemOwners_areGrouped_andAnonymousOnesHaveNoSource() {
        assertEquals(
            RecentOwners.SCREENSHOTS, RecentOwners.sourceKey("com.samsung.android.app.smartcapture")
        )
        assertEquals(RecentOwners.SAVED, RecentOwners.sourceKey("com.google.android.documentsui"))
        assertEquals("com.example.camera", RecentOwners.sourceKey("com.example.camera"))
        assertNull(RecentOwners.sourceKey("com.android.providers.media.module"))
        assertNull(RecentOwners.sourceKey(null))
    }

    @Test
    fun choices_listEachSourceOnce_newestFirst_withoutUnnamedOnes() {
        val files = listOf(
            file("/a", 5, "com.android.systemui"),
            file("/b", 4, "gone.app"),
            file("/c", 3, "com.samsung.android.app.smartcapture"),
            file("/d", 2, "com.example.camera")
        )
        val choices = RecentsContent.choices(files) { if (it == "gone.app") null else it }
        assertEquals(
            listOf(RecentOwners.SCREENSHOTS, "com.example.camera"), choices.map { it.key }
        )
    }

    @Test
    fun choices_stopAskingForLabelsOnceThereAreEnough() {
        val asked = mutableListOf<String>()
        val files = (1..20).map { file("/$it", it.toLong(), "app$it") }
        RecentsContent.choices(files) {
            asked += it
            it
        }
        assertEquals(8, asked.size)
    }

    @Test
    fun all_listsFilesAndFolders() {
        val state = RecentsContent.state(data, RecentsMode.ALL, null)
        assertEquals(listOf("/shot.png", "/saved.pdf", "/photo.jpg", "/folder"), paths(state))
        assertEquals(3, state.sources.choices.size)
    }

    @Test
    fun chosenSource_keepsItsFiles_andHidesFolders() {
        val state = RecentsContent.state(data, RecentsMode.ALL, RecentOwners.SAVED)
        assertEquals(listOf("/saved.pdf"), paths(state))
        assertEquals(RecentOwners.SAVED, state.sources.selected)
    }

    @Test
    fun folders_haveNoSources_whateverWasChosen() {
        val state = RecentsContent.state(data, RecentsMode.FOLDERS, RecentOwners.SAVED)
        assertEquals(listOf("/folder"), paths(state))
        assertEquals(RecentSources(), state.sources)
    }

    @Test
    fun missingSource_showsEverything() {
        val state = RecentsContent.state(data, RecentsMode.FILES, "uninstalled.app")
        assertEquals(listOf("/shot.png", "/saved.pdf", "/photo.jpg"), paths(state))
        assertNull(state.sources.selected)
    }

    @Test
    fun singleSource_isNotOffered() {
        val one = data.copy(choices = data.choices.take(1))
        assertEquals(RecentSources(), RecentsContent.state(one, RecentsMode.ALL, null).sources)
    }

    @Test
    fun fileLimit_isAppliedAfterTheSourceFilter() {
        val files = (1..100).map { file("/camera/$it", 1000L - it, "com.example.camera") } +
            (1..5).map { file("/shots/$it", it.toLong(), "com.android.systemui") }
        val many = RecentsData(files, emptyList(), RecentsContent.choices(files) { it })
        assertEquals(60, RecentsContent.state(many, RecentsMode.FILES, null).entries.size)
        assertEquals(
            5,
            RecentsContent.state(many, RecentsMode.FILES, RecentOwners.SCREENSHOTS).entries.size
        )
    }
}
