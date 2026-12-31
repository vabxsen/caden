package com.vabxsen.caden.data.make

import com.vabxsen.caden.data.files.pdf.PdfFile
import com.vabxsen.caden.data.files.pdf.PdfName
import com.vabxsen.caden.data.files.pdf.PdfStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ImagePdfWriterTest {

    /** Any bytes will do: the writer doesn't look inside. These include words a careless reader trips over. */
    private fun jpeg(seed: Int) = byteArrayOf(-1, -40, seed.toByte()) + "endstream endobj $seed".toByteArray() + ByteArray(500) { (it * seed).toByte() }

    private fun build(vararg sizes: PixelSize): ByteArray {
        val out = ByteArrayOutputStream()
        val writer = ImagePdfWriter(out)
        sizes.forEachIndexed { index, size -> writer.addPage(jpeg(index + 1), size, PageLayout.of(size)) }
        writer.finish()
        return out.toByteArray()
    }

    @Test
    fun `every page comes back in order with its own picture`() {
        val sizes = arrayOf(PixelSize(1800, 2400), PixelSize(2400, 1800), PixelSize(10, 10))
        val pdf = checkNotNull(PdfFile.open(ByteBuffer.wrap(build(*sizes)), null))
        val tree = checkNotNull(pdf.dict(checkNotNull(pdf.dict(pdf.trailer["Root"]))["Pages"]))
        assertEquals(3, (pdf.resolve(tree["Count"]) as Number).toInt())
        val pages = checkNotNull(pdf.array(tree["Kids"])).map { checkNotNull(pdf.dict(it)) }
        assertEquals(3, pages.size)
        pages.forEachIndexed { index, page ->
            assertEquals("Page", pdf.name(page["Type"]))
            val layout = PageLayout.of(sizes[index])
            assertEquals(
                listOf(0, 0, layout.pageWidth, layout.pageHeight),
                checkNotNull(pdf.array(page["MediaBox"])).map { (it as Number).toInt() },
            )
            val pictures = checkNotNull(pdf.dict(checkNotNull(pdf.dict(page["Resources"]))["XObject"]))
            val picture = pdf.resolve(pictures["P"]) as PdfStream
            assertEquals(PdfName("DCTDecode"), picture.dict["Filter"])
            assertEquals(sizes[index].width, (picture.dict["Width"] as Number).toInt())
            assertEquals(sizes[index].height, (picture.dict["Height"] as Number).toInt())
            assertEquals(jpeg(index + 1).size, (picture.dict["Length"] as Number).toInt())
        }
    }

    @Test
    fun `the table at the end points at every object`() {
        val bytes = build(*Array(40) { PixelSize(100 + it, 200) })
        val text = String(bytes, Charsets.ISO_8859_1)
        val table = text.substringAfterLast("startxref\n").substringBefore("\n").toInt()
        assertTrue(text.startsWith("xref\n", table))
        val lines = text.substring(table).lines()
        val count = lines[1].substringAfter(' ').toInt()
        assertEquals(3 + 40 * 3 + 1, count)
        for (number in 1 until count) {
            // Each line is exactly 20 bytes long, as PDF asks: 19 and the line break.
            assertEquals(19, lines[2 + number].length)
            val offset = lines[2 + number].take(10).toInt()
            assertTrue("object $number", text.startsWith("$number 0 obj\n", offset))
        }
    }

    @Test
    fun `numbers are written with a point in every language`() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG-u-nu-arab"))
            val text = String(build(PixelSize(3000, 4000)), Charsets.ISO_8859_1)
            assertTrue(text.contains("q 595.00 0 0 793.33 0.00 24.33 cm /P Do Q"))
            assertNotNull(PdfFile.open(ByteBuffer.wrap(text.toByteArray(Charsets.ISO_8859_1)), null))
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test
    fun `a PDF with no pages is refused`() {
        assertThrows(IllegalStateException::class.java) { ImagePdfWriter(ByteArrayOutputStream()).finish() }
    }
}
