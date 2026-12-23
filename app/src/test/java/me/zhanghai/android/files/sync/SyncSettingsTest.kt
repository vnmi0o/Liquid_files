/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.sync

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncSettingsTest {
    private val folder = JSONObject(
        """{"id": "a", "type": "sendreceive", "versioning": {"type": "simple",
            "params": {"keep": "3", "custom": "x"}, "cleanupIntervalS": 7200,
            "fsPath": "/old", "fsType": "basic"}}"""
    )

    @Test
    fun versionsChangeKeepsTheRest() {
        val change = SyncSettings.withVersionsParam(folder, "cleanoutDays", "14")
        assertEquals(1, change.length())
        val versions = change.getJSONObject("versioning")
        assertEquals("simple", versions.getString("type"))
        assertEquals(7200, versions.getInt("cleanupIntervalS"))
        assertEquals("/old", versions.getString("fsPath"))
        val params = versions.getJSONObject("params")
        assertEquals("14", params.get("cleanoutDays"))
        assertEquals("3", params.get("keep"))
        assertEquals("x", params.get("custom"))
        assertFalse(folder.getJSONObject("versioning").getJSONObject("params").has("cleanoutDays"))
    }

    @Test
    fun versionsTypeBringsItsDefaults() {
        val staggered = SyncSettings.withVersionsType(folder, SyncSettings.VERSIONS_STAGGERED)
        assertEquals("31536000", SyncSettings.versionsParam(staggered, "maxAge"))
        val simple = SyncSettings.withVersionsType(folder, SyncSettings.VERSIONS_SIMPLE)
        assertEquals("3", SyncSettings.versionsParam(simple, "keep"))
        assertEquals("0", SyncSettings.versionsParam(simple, "cleanoutDays"))
        val off = SyncSettings.withVersionsType(folder, SyncSettings.VERSIONS_OFF)
        assertEquals("", off.getJSONObject("versioning").getString("type"))
        assertEquals("/old", SyncSettings.versionsValue(off, "fsPath"))
    }

    @Test
    fun versionsWithoutParams() {
        val bare = JSONObject("""{"versioning": {"type": "", "params": null}}""")
        assertEquals(SyncSettings.VERSIONS_OFF, SyncSettings.versionsType(bare))
        val trash = SyncSettings.withVersionsType(bare, SyncSettings.VERSIONS_TRASH)
        assertEquals("0", SyncSettings.versionsParam(trash, "cleanoutDays"))
        assertEquals(SyncSettings.VERSIONS_OFF, SyncSettings.versionsType(JSONObject()))
    }

    @Test
    fun lists() {
        assertEquals(
            listOf("tcp://a:1", "dynamic", "quic://b"),
            SyncSettings.splitList(" tcp://a:1, dynamic\n\nquic://b\n")
        )
        assertTrue(SyncInput.DEVICE_ADDRESSES.accepts("dynamic\ntcp://192.168.1.5:22000"))
        assertTrue(SyncInput.DEVICE_ADDRESSES.accepts(""))
        assertFalse(SyncInput.DEVICE_ADDRESSES.accepts("192.168.1.5"))
        assertFalse(SyncInput.DEVICE_ADDRESSES.accepts("tcp://"))
        assertFalse(SyncInput.DEVICE_ADDRESSES.accepts("tcp://a b"))
        assertFalse(SyncInput.LISTEN_ADDRESSES.accepts("dynamic"))
        assertTrue(SyncInput.LISTEN_ADDRESSES.accepts("default, tcp://:22001"))
        assertTrue(SyncInput.DISCOVERY_SERVERS.accepts("default-v4"))
    }

    @Test
    fun patterns() {
        assertEquals(emptyList<String>(), SyncSettings.patternLines(" \n\n"))
        assertEquals(
            listOf("// note", "", "*.tmp"), SyncSettings.patternLines("// note\r\n\r\n*.tmp\r\n")
        )
        assertEquals(1, SyncSettings.patternCount(listOf("// note", "", "*.tmp")))
    }

    @Test
    fun sizes() {
        fun format(text: String) = SyncSettings.parseSize(text)?.let { SyncSettings.formatSize(it) }
        assertEquals("1 %", format("1%"))
        assertEquals("2.5 GB", format(" 2,5 gb "))
        assertEquals("500 MB", format("500 m"))
        assertEquals("0 %", format("0"))
        assertNull(format("5"))
        assertNull(format("101 %"))
        assertNull(format("-1 GB"))
        assertNull(format("GB"))
        assertEquals("0", SyncSettings.formatSize(null))
    }

    @Test
    fun numbers() {
        assertTrue(SyncInput.NUMBER.accepts(" 5 ", 1, 10))
        assertFalse(SyncInput.NUMBER.accepts("0", 1, 10))
        assertFalse(SyncInput.NUMBER.accepts("11", 1, 10))
        assertFalse(SyncInput.NUMBER.accepts("", 0, 10))
        assertFalse(SyncInput.NUMBER.accepts("99999999999999999999"))
    }

    @Test
    fun timeUnits() {
        assertEquals(SyncSettings.TimeUnit.DAYS, SyncSettings.timeUnit(172800))
        assertEquals(SyncSettings.TimeUnit.HOURS, SyncSettings.timeUnit(3600))
        assertEquals(SyncSettings.TimeUnit.MINUTES, SyncSettings.timeUnit(5400))
        assertEquals(SyncSettings.TimeUnit.SECONDS, SyncSettings.timeUnit(90))
    }
}
