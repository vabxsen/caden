package com.vabxsen.caden.data.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class DocTextTest {

    @Test
    fun joinsCompressedAndUnicodePieces() {
        val doc = word97(listOf(Piece("Hello\r", compressed = true), Piece("Wörld € ✓\r", compressed = false)))
        assertEquals("Hello\nWörld € ✓", text(doc))
    }

    @Test
    fun readsOnlyTheMainText() {
        // Footnotes and headers follow the main text in the same pieces.
        val doc = word97(listOf(Piece("Body\rFootnote\r", compressed = true)), ccpText = "Body\r".length)
        assertEquals("Body", text(doc))
    }

    @Test
    fun skipsFormattingBlocksBeforeThePieceTable() {
        val doc = word97(listOf(Piece("After Prc\r", compressed = true)), prc = true)
        assertEquals("After Prc", text(doc))
    }

    @Test
    fun keepsFieldResultsAndDropsFieldCodes() {
        val raw = "See \u0013 HYPERLINK \"https://x\" \u0014the site\u0015, page \u0013 PAGE \u00143\u0015.\r"
        assertEquals("See the site, page 3.", DocText.clean(raw).text)
        // A field inside a field's result, and one with no result.
        assertEquals("ab", DocText.clean("a\u0013 IF \u0014\u0013 REF \u0014b\u0015\u0015\u0013 TOC \u0015").text)
    }

    @Test
    fun tablesBecomeTabsAndLines() {
        assertEquals("Name\tAge\nAda\t36\nAfter", DocText.clean("Name\u0007Age\u0007\u0007Ada\u000736\u0007\u0007After\r").text)
    }

    @Test
    fun breaksAndSpecialCharacters() {
        val raw = "Line\u000Bbreak\u000Cpage\rnon\u001Ebreaking op\u001Ftional\u0001\u0008\u0002\u0005 end\r"
        assertEquals("Line\nbreak\npage\nnon-breaking optional end", DocText.clean(raw).text)
    }

    @Test
    fun longTextIsCutOff() {
        val result = DocText.clean("x".repeat(DocText.MAX_CHARS + 10))
        assertTrue(result.truncated)
        assertEquals(DocText.MAX_CHARS, result.text.length)
        assertFalse(DocText.clean("short").truncated)
    }

    @Test
    fun encryptedFileNeedsAPassword() {
        val doc = word97(listOf(Piece("Secret\r", compressed = true)), flags = 0x0100 or 0x0200)
        assertEquals(FileError.PasswordProtected, error(doc))
    }

    @Test
    fun passwordProtectedDocxNeedsAPassword() {
        val cfb = CfbBuilder.build(mapOf("EncryptionInfo" to ByteArray(8), "EncryptedPackage" to ByteArray(64)))
        assertEquals(FileError.PasswordProtected, error(cfb))
    }

    @Test
    fun otherOfficeFilesAreUnsupported() {
        assertEquals(FileError.Unsupported, error(CfbBuilder.build(mapOf("Workbook" to ByteArray(64)))))
        assertEquals(FileError.Unsupported, error(CfbBuilder.build(mapOf("PowerPoint Document" to ByteArray(64)))))
    }

    @Test
    fun damagedFilesAreCorrupt() {
        // Not a Word header.
        assertEquals(FileError.Corrupt, error(CfbBuilder.build(mapOf("WordDocument" to ByteArray(64), "1Table" to ByteArray(8)))))
        // No table stream.
        val doc = word97Streams(listOf(Piece("x\r", compressed = true)))
        assertEquals(FileError.Corrupt, error(CfbBuilder.build(mapOf("WordDocument" to doc.first))))
        // A piece that points past the end of the text.
        val broken = word97Streams(listOf(Piece("x\r", compressed = true)), fcShift = 1_000_000)
        assertEquals(FileError.Corrupt, error(CfbBuilder.build(mapOf("WordDocument" to broken.first, "1Table" to broken.second))))
    }

    @Test
    fun word95SavedInFull() {
        val text = "Old text\rSecond paragraph\r"
        val word = word6Header(ccpText = text.length)
        CfbBuilder.putInt(word, 0x18, 0x200)
        text.toByteArray(Charsets.ISO_8859_1).copyInto(word, 0x200)
        assertEquals("Old text\nSecond paragraph", text(CfbBuilder.build(mapOf("WordDocument" to word))))
    }

    @Test
    fun word95FastSavedIsReadPieceByPiece() {
        // Two pieces, stored out of order; the file is Russian (lid 0x0419), so its bytes are cp1251.
        val first = "Привет, ".toByteArray(charset("windows-1251"))
        val second = "мир\r".toByteArray(charset("windows-1251"))
        val word = word6Header(ccpText = first.size + second.size, flags = 0x0004, lid = 0x0419)
        second.copyInto(word, 0x200)
        first.copyInto(word, 0x280)
        val clx = 0x300
        word[clx] = 0x02
        CfbBuilder.putInt(word, clx + 1, 3 * 4 + 2 * 8)
        val plc = clx + 5
        CfbBuilder.putInt(word, plc, 0)
        CfbBuilder.putInt(word, plc + 4, first.size)
        CfbBuilder.putInt(word, plc + 8, first.size + second.size)
        CfbBuilder.putInt(word, plc + 12 + 2, 0x280)
        CfbBuilder.putInt(word, plc + 12 + 8 + 2, 0x200)
        CfbBuilder.putInt(word, 0x160, clx)
        CfbBuilder.putInt(word, 0x164, 5 + 3 * 4 + 2 * 8)
        assertEquals("Привет, мир", text(CfbBuilder.build(mapOf("WordDocument" to word))))
    }

    @Test
    fun word95CodePageFollowsTheLanguage() {
        assertEquals("windows-1251", DocText.charsetFor(0x0419).name())
        assertEquals("windows-1250", DocText.charsetFor(0x0415).name())
        assertEquals("windows-1251", DocText.charsetFor(0x0C1A).name())
        assertEquals("windows-1250", DocText.charsetFor(0x041A).name())
        assertEquals("windows-1252", DocText.charsetFor(0x0409).name())
        assertEquals("windows-1252", DocText.charsetFor(0x0411).name())
    }

    /** A Word 6 or 95 FIB (identified by 0xA5DC, nFib 104) in a WordDocument stream of 1 KB. */
    private fun word6Header(ccpText: Int, flags: Int = 0, lid: Int = 0x0409): ByteArray {
        val word = ByteArray(0x400)
        CfbBuilder.putShort(word, 0x00, 0xA5DC)
        CfbBuilder.putShort(word, 0x02, 104)
        CfbBuilder.putShort(word, 0x06, lid)
        CfbBuilder.putShort(word, 0x0A, flags)
        CfbBuilder.putInt(word, 0x34, ccpText)
        return word
    }

    private class Piece(val text: String, val compressed: Boolean)

    private fun text(file: ByteArray): String {
        val result = DocText.extract(Cfb.parse(file)!!)
        check(result is FileResult.Success) { "expected text, got $result" }
        return result.value.text
    }

    private fun error(file: ByteArray): FileError {
        val result = DocText.extract(Cfb.parse(file)!!)
        check(result is FileResult.Failure) { "expected an error, got $result" }
        return result.error
    }

    private fun word97(
        pieces: List<Piece>,
        ccpText: Int = pieces.sumOf { it.text.length },
        flags: Int = 0x0200,
        prc: Boolean = false,
    ): ByteArray {
        val (word, table) = word97Streams(pieces, ccpText, flags, prc)
        return CfbBuilder.build(mapOf("WordDocument" to word, if (flags and 0x0200 != 0) "1Table" to table else "0Table" to table))
    }

    /** A Word 97 FIB with its text after it, and a table stream holding the Clx. */
    private fun word97Streams(
        pieces: List<Piece>,
        ccpText: Int = pieces.sumOf { it.text.length },
        flags: Int = 0x0200,
        prc: Boolean = false,
        fcShift: Int = 0,
    ): Pair<ByteArray, ByteArray> {
        val fib = ByteArray(0x400)
        CfbBuilder.putShort(fib, 0x00, 0xA5EC)
        CfbBuilder.putShort(fib, 0x02, 0x00C1)
        CfbBuilder.putShort(fib, 0x0A, flags)
        CfbBuilder.putShort(fib, 0x20, 14)
        CfbBuilder.putShort(fib, 0x3E, 22)
        CfbBuilder.putInt(fib, 0x40 + 3 * 4, ccpText)
        CfbBuilder.putShort(fib, 0x98, 93)

        val word = ByteArrayOutputStream()
        word.write(fib)
        val cps = ArrayList<Int>()
        val fcs = ArrayList<Int>()
        var cp = 0
        for (piece in pieces) {
            cps += cp
            if (piece.compressed) {
                fcs += ((word.size() + fcShift) * 2) or 0x40000000
                word.write(piece.text.toByteArray(charset("windows-1252")))
            } else {
                fcs += word.size() + fcShift
                word.write(piece.text.toByteArray(Charsets.UTF_16LE))
            }
            cp += piece.text.length
        }
        cps += cp

        val plc = ByteArray(cps.size * 4 + pieces.size * 8)
        cps.forEachIndexed { i, value -> CfbBuilder.putInt(plc, i * 4, value) }
        fcs.forEachIndexed { i, fc -> CfbBuilder.putInt(plc, cps.size * 4 + i * 8 + 2, fc) }
        val table = ByteArrayOutputStream()
        table.write(ByteArray(16)) // Clx needn't start at 0.
        val clxStart = table.size()
        if (prc) table.write(byteArrayOf(0x01, 0x02, 0x00, 0x7F, 0x7F))
        table.write(0x02)
        table.write(ByteArray(4).also { CfbBuilder.putInt(it, 0, plc.size) })
        table.write(plc)
        val tableBytes = table.toByteArray()

        val wordBytes = word.toByteArray()
        CfbBuilder.putInt(wordBytes, 0x9A + 33 * 8, clxStart)
        CfbBuilder.putInt(wordBytes, 0x9A + 33 * 8 + 4, tableBytes.size - clxStart)
        return wordBytes to tableBytes
    }
}
