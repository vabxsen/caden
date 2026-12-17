package com.vabxsen.caden.viewer.text

import androidx.compose.runtime.Immutable
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.BitSet

/**
 * A text file ready to show.
 *
 * @property lines what the viewer lays out, one list item each. A very long line is split into several, so
 *   no single item is huge (a 10 MB file with no line breaks would otherwise be one item).
 * @property lineCount the file's own line count, for File info.
 * @property truncated true if only the first [MAX_BYTES] were read.
 * @property continued which of [lines] go on in the next one (pieces of a very long line).
 */
@Immutable
class TextDocument(
    val lines: List<String>,
    val lineCount: Int,
    val truncated: Boolean,
    val charset: Charset,
    private val continued: BitSet = BitSet(),
) {
    val isEmpty: Boolean get() = lines.size == 1 && lines[0].isEmpty()

    /** How many characters the text has (line breaks counted as one each). */
    val charCount: Int get() = lines.sumOf { it.length } + lines.size - 1 - continued.cardinality()

    /** The text as it was read, with each line break as `\n` and long lines whole again (for printing). */
    fun fullText(): String = buildString(charCount.coerceAtLeast(0)) {
        for (i in lines.indices) {
            append(lines[i])
            if (i < lines.size - 1 && !continued[i]) append('\n')
        }
    }

    companion object {
        /** The viewer reads at most this much of a file (the spec's 10 MB). */
        const val MAX_BYTES = 10 * 1024 * 1024

        /** Lines longer than this are shown as several list items. */
        const val MAX_LINE_CHARS = 4_000

        private val UTF8_BOM = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        private val UTF16LE_BOM = byteArrayOf(0xFF.toByte(), 0xFE.toByte())
        private val UTF16BE_BOM = byteArrayOf(0xFE.toByte(), 0xFF.toByte())

        /**
         * Decodes the first [length] bytes: UTF-16 if there is a UTF-16 byte-order mark, otherwise UTF-8,
         * falling back to ISO-8859-1 if the bytes aren't valid UTF-8. When [truncated], a character cut in
         * half at the end is dropped rather than turning the whole file into ISO-8859-1.
         */
        fun decode(bytes: ByteArray, length: Int, truncated: Boolean): TextDocument {
            val (charset, text) = when {
                bytes.startsWith(UTF16LE_BOM, length) ->
                    Charsets.UTF_16LE to String(bytes, 2, evenLength(length - 2), Charsets.UTF_16LE)
                bytes.startsWith(UTF16BE_BOM, length) ->
                    Charsets.UTF_16BE to String(bytes, 2, evenLength(length - 2), Charsets.UTF_16BE)
                else -> {
                    val start = if (bytes.startsWith(UTF8_BOM, length)) UTF8_BOM.size else 0
                    val end = if (truncated) utf8CompleteEnd(bytes, start, length) else length
                    strictUtf8(bytes, start, end)?.let { Charsets.UTF_8 to it }
                        ?: (Charsets.ISO_8859_1 to String(bytes, start, length - start, Charsets.ISO_8859_1))
                }
            }
            return split(text, truncated, charset)
        }

        /** Splits into lines at `\r\n`, `\n` or `\r`, and splits long lines for display. */
        internal fun split(text: String, truncated: Boolean, charset: Charset): TextDocument {
            val lines = ArrayList<String>()
            val continued = BitSet()
            var lineCount = 0
            var lineStart = 0
            var i = 0
            while (i <= text.length) {
                val atEnd = i == text.length
                val c = if (atEnd) '\n' else text[i]
                if (c == '\n' || c == '\r') {
                    // Text that ends with a line break has no empty line after it.
                    if (!atEnd || lineStart < text.length || lineCount == 0) {
                        addDisplayLines(text, lineStart, i, lines, continued)
                        lineCount++
                    }
                    if (!atEnd && c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                    lineStart = i + 1
                }
                i++
            }
            return TextDocument(lines, lineCount, truncated, charset, continued)
        }

        private fun addDisplayLines(text: String, start: Int, end: Int, into: MutableList<String>, continued: BitSet) {
            var from = start
            while (end - from > MAX_LINE_CHARS) {
                var to = from + MAX_LINE_CHARS
                // Never split a surrogate pair (an emoji, say) across two items.
                if (Character.isHighSurrogate(text[to - 1])) to--
                continued.set(into.size)
                into += text.substring(from, to)
                from = to
            }
            into += text.substring(from, end)
        }

        private fun strictUtf8(bytes: ByteArray, start: Int, end: Int): String? = try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes, start, end - start))
                .toString()
        } catch (_: CharacterCodingException) {
            null
        }

        /** Where the last complete UTF-8 character ends, so a sequence cut off by truncation is dropped. */
        internal fun utf8CompleteEnd(bytes: ByteArray, start: Int, end: Int): Int {
            var lead = end - 1
            // Step back over up to three continuation bytes (10xxxxxx) to the sequence's first byte.
            while (lead >= start && lead > end - 4 && bytes[lead].toInt() and 0xC0 == 0x80) lead--
            if (lead < start) return end
            val b = bytes[lead].toInt() and 0xFF
            val needed = when {
                b < 0x80 -> 1
                b shr 5 == 0x06 -> 2
                b shr 4 == 0x0E -> 3
                b shr 3 == 0x1E -> 4
                else -> return end // Not a lead byte: leave it to the strict decoder.
            }
            return if (lead + needed > end) lead else end
        }

        /** UTF-16 needs whole two-byte units; an odd last byte is dropped. */
        private fun evenLength(length: Int): Int = length - length % 2

        private fun ByteArray.startsWith(prefix: ByteArray, length: Int): Boolean =
            length >= prefix.size && prefix.indices.all { this[it] == prefix[it] }
    }
}
