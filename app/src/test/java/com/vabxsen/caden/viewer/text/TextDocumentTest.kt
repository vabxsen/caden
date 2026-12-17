package com.vabxsen.caden.viewer.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextDocumentTest {

    private fun decode(bytes: ByteArray, truncated: Boolean = false) =
        TextDocument.decode(bytes, bytes.size, truncated)

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    // --- Character sets ---

    @Test
    fun utf8_isDecoded() {
        val doc = decode("Grüße, 東京 🙂".toByteArray(Charsets.UTF_8))
        assertEquals(Charsets.UTF_8, doc.charset)
        assertEquals(listOf("Grüße, 東京 🙂"), doc.lines)
    }

    @Test
    fun utf8Bom_isDropped() {
        val doc = decode(bytes(0xEF, 0xBB, 0xBF) + "hi".toByteArray())
        assertEquals(listOf("hi"), doc.lines)
    }

    @Test
    fun utf16Boms_areRead() {
        val le = decode(bytes(0xFF, 0xFE) + "héllo".toByteArray(Charsets.UTF_16LE))
        assertEquals(Charsets.UTF_16LE, le.charset)
        assertEquals(listOf("héllo"), le.lines)
        val be = decode(bytes(0xFE, 0xFF) + "héllo".toByteArray(Charsets.UTF_16BE))
        assertEquals(Charsets.UTF_16BE, be.charset)
        assertEquals(listOf("héllo"), be.lines)
    }

    @Test
    fun utf16_oddLastByte_isDropped() {
        val doc = decode(bytes(0xFF, 0xFE) + "ab".toByteArray(Charsets.UTF_16LE) + bytes(0x41))
        assertEquals(listOf("ab"), doc.lines)
    }

    @Test
    fun invalidUtf8_fallsBackToLatin1() {
        // "café" in ISO-8859-1: the lone 0xE9 is not valid UTF-8.
        val doc = decode("café".toByteArray(Charsets.ISO_8859_1))
        assertEquals(Charsets.ISO_8859_1, doc.charset)
        assertEquals(listOf("café"), doc.lines)
    }

    @Test
    fun truncated_cutCharacterAtEnd_isDroppedNotLatin1() {
        val full = "ab€".toByteArray(Charsets.UTF_8) // € is three bytes
        val cut = full.copyOf(full.size - 1)
        val doc = decode(cut, truncated = true)
        assertEquals(Charsets.UTF_8, doc.charset)
        assertEquals(listOf("ab"), doc.lines)
        assertTrue(doc.truncated)
    }

    @Test
    fun utf8CompleteEnd_keepsWholeCharacters() {
        val emoji = "🙂".toByteArray(Charsets.UTF_8) // four bytes
        assertEquals(4, TextDocument.utf8CompleteEnd(emoji, 0, 4))
        assertEquals(0, TextDocument.utf8CompleteEnd(emoji, 0, 3))
        assertEquals(0, TextDocument.utf8CompleteEnd(emoji, 0, 1))
        assertEquals(2, TextDocument.utf8CompleteEnd("ab".toByteArray(), 0, 2))
    }

    // --- Lines ---

    @Test
    fun lineBreaks_allKinds() {
        val doc = TextDocument.split("a\r\nb\nc\rd", truncated = false, charset = Charsets.UTF_8)
        assertEquals(listOf("a", "b", "c", "d"), doc.lines)
        assertEquals(4, doc.lineCount)
    }

    @Test
    fun trailingBreak_addsNoEmptyLine() {
        val doc = TextDocument.split("a\nb\n", truncated = false, charset = Charsets.UTF_8)
        assertEquals(listOf("a", "b"), doc.lines)
        assertEquals(2, doc.lineCount)
    }

    @Test
    fun blankLines_areKept() {
        val doc = TextDocument.split("a\n\n\nb", truncated = false, charset = Charsets.UTF_8)
        assertEquals(listOf("a", "", "", "b"), doc.lines)
    }

    @Test
    fun emptyText_isEmpty() {
        val doc = decode(ByteArray(0))
        assertTrue(doc.isEmpty)
        assertEquals(1, doc.lineCount)
        assertFalse(decode("x".toByteArray()).isEmpty)
    }

    @Test
    fun longLine_isSplitForDisplay_butCountsOnce() {
        val text = "x".repeat(TextDocument.MAX_LINE_CHARS * 2 + 5)
        val doc = TextDocument.split(text, truncated = false, charset = Charsets.UTF_8)
        assertEquals(3, doc.lines.size)
        assertEquals(1, doc.lineCount)
        assertEquals(text, doc.lines.joinToString(""))
    }

    @Test
    fun longLine_neverSplitsAnEmoji() {
        val text = "x".repeat(TextDocument.MAX_LINE_CHARS - 1) + "🙂" + "y"
        val doc = TextDocument.split(text, truncated = false, charset = Charsets.UTF_8)
        assertEquals(2, doc.lines.size)
        assertEquals(TextDocument.MAX_LINE_CHARS - 1, doc.lines[0].length)
        assertEquals("🙂y", doc.lines[1])
    }

    @Test
    fun fullText_joinsLongLinesBackAndUsesNewlines() {
        val long = "x".repeat(TextDocument.MAX_LINE_CHARS * 2 + 5)
        val doc = TextDocument.split("one\r\n$long\rthree\n\nfive", truncated = false, charset = Charsets.UTF_8)
        val expected = "one\n$long\nthree\n\nfive"
        assertEquals(expected, doc.fullText())
        assertEquals(expected.length, doc.charCount)
    }

    @Test
    fun fullText_ofEmptyText_isEmpty() {
        val doc = TextDocument.split("", truncated = false, charset = Charsets.UTF_8)
        assertEquals("", doc.fullText())
        assertEquals(0, doc.charCount)
    }
}
