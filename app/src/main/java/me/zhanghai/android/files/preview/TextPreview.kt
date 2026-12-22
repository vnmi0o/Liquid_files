/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.preview

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** The beginning of a text file, cut into pieces that a list can show one by one. */
class TextPreview(val chunks: List<String>, val isTruncated: Boolean) {
    companion object {
        const val MAX_BYTES = 128 * 1024
        private const val CHUNK_LINES = 40
        private const val CHUNK_CHARS = 2000

        /** Reads up to [limit] bytes and one more, which tells whether there would be more. */
        fun readHead(input: InputStream, limit: Int = MAX_BYTES): ByteArray {
            val buffer = ByteArray(limit + 1)
            var size = 0
            while (size < buffer.size) {
                val count = input.read(buffer, size, buffer.size - size)
                if (count == -1) {
                    break
                }
                size += count
            }
            return buffer.copyOf(size)
        }

        /** Null when [head] (from [readHead]) is not text. [fallback] is for what is not UTF-8. */
        fun create(head: ByteArray, fallback: Charset, limit: Int = MAX_BYTES): TextPreview? {
            val isTruncated = head.size > limit
            val bytes = if (isTruncated) head.copyOf(limit) else head
            val text = decode(bytes, isTruncated, fallback)
            if ('\u0000' in text) {
                return null
            }
            return TextPreview(split(text, CHUNK_LINES, CHUNK_CHARS), isTruncated)
        }

        private fun decode(bytes: ByteArray, isTruncated: Boolean, fallback: Charset): String {
            if (bytes.size >= 2) {
                val first = bytes[0].toInt() and 0xFF
                val second = bytes[1].toInt() and 0xFF
                if ((first == 0xFF && second == 0xFE) || (first == 0xFE && second == 0xFF)) {
                    return String(bytes, Charsets.UTF_16)
                }
            }
            val output = CharBuffer.allocate(bytes.size + 1)
            // A cut can fall inside a character, whose rest is then simply left unread.
            val result = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes), output, !isTruncated)
            if (result.isError) {
                return String(bytes, fallback)
            }
            output.flip()
            return output.toString().removePrefix("\uFEFF")
        }

        /**
         * Splits after line breaks, at most [maxLines] lines or about [maxChars] characters each.
         * The break between two pieces is dropped, as each piece starts a new line anyway.
         */
        fun split(text: String, maxLines: Int, maxChars: Int): List<String> {
            val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
            val chunks = mutableListOf<String>()
            var start = 0
            var lines = 0
            var index = 0
            while (index < normalized.length) {
                val isBreak = normalized[index] == '\n'
                if (isBreak) {
                    ++lines
                }
                val length = index - start
                if (isBreak && (lines >= maxLines || length >= maxChars)) {
                    chunks += normalized.substring(start, index)
                    start = index + 1
                    lines = 0
                } else if (length >= maxChars * 2 && !normalized[index].isLowSurrogate()) {
                    // One endless line, such as minified code.
                    chunks += normalized.substring(start, index)
                    start = index
                    lines = 0
                }
                ++index
            }
            if (start < normalized.length) {
                chunks += normalized.substring(start)
            }
            return chunks
        }
    }
}
