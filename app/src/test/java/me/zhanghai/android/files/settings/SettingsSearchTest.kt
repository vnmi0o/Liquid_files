/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.settings

import me.zhanghai.android.files.settings.SettingsSearch.Entry
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsSearchTest {
    private val entries = listOf(
        Entry(0, null, true, "Interface"),
        Entry(1, 0, false, "Language System default"),
        Entry(2, 0, false, "Night mode Follow system"),
        Entry(3, null, true, "Behavior"),
        Entry(4, 3, false, "Default folder Internal shared storage"),
        Entry(5, 3, false, "Root access mode Automatic")
    )

    @Test
    fun blankQueryShowsEverything() {
        assertEquals(entries.map { it.id }.toSet(), SettingsSearch.visibleIds("  ", entries))
    }

    @Test
    fun matchingSettingKeepsItsGroupOnly() {
        assertEquals(setOf(0, 2), SettingsSearch.visibleIds("night", entries))
    }

    @Test
    fun searchIgnoresCaseAndNeedsEveryWord() {
        assertEquals(setOf(3, 5), SettingsSearch.visibleIds("ROOT automatic", entries))
        assertEquals(emptySet<Int>(), SettingsSearch.visibleIds("root night", entries))
    }

    @Test
    fun matchingGroupTitleShowsAllItsChildren() {
        assertEquals(setOf(3, 4, 5), SettingsSearch.visibleIds("behavior", entries))
    }

    @Test
    fun noMatchHidesEverything() {
        assertEquals(emptySet<Int>(), SettingsSearch.visibleIds("zzz", entries))
    }
}
