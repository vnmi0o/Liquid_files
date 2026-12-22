/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.preview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextPreviewTest {
    @Test
    fun readsOnlyTheHead() {
        val head = TextPreview.readHead(ByteArray(100) { 'a'.code.toByte() }.inputStream(), 10)
        assertEquals(11, head.size)
        val preview = TextPreview.create(head, Charsets.ISO_8859_1, 10)!!
        assertTrue(preview.isTruncated)
        assertEquals(listOf("aaaaaaaaaa"), preview.chunks)
    }

    @Test
    fun cutInsideACharacterIsStillUtf8() {
        // The second byte of the last letter is beyond the limit.
        val head = "ab\u00E9c".toByteArray().copyOf(4)
        val preview = TextPreview.create(head, Charsets.ISO_8859_1, 3)!!
        assertEquals(listOf("ab"), preview.chunks)
    }

    @Test
    fun fallsBackForOtherCharsets() {
        val preview = TextPreview.create(byteArrayOf(0x61, 0xE9.toByte()), Charsets.ISO_8859_1)!!
        assertFalse(preview.isTruncated)
        assertEquals(listOf("a\u00E9"), preview.chunks)
    }

    @Test
    fun binaryIsNotText() {
        assertNull(TextPreview.create(byteArrayOf(1, 0, 2), Charsets.ISO_8859_1))
    }

    @Test
    fun splitLosesNoLines() {
        val lines = (1..95).map { "line $it" }
        val chunks = TextPreview.split(lines.joinToString("\r\n"), 40, 2000)
        assertEquals(3, chunks.size)
        assertEquals(lines, chunks.joinToString("\n").split("\n"))
    }

    @Test
    fun splitCutsOneEndlessLine() {
        val text = "x".repeat(10_000)
        val chunks = TextPreview.split(text, 40, 2000)
        assertTrue(chunks.all { it.length <= 4000 })
        assertEquals(text, chunks.joinToString(""))
    }
}
