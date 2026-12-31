package com.vabxsen.caden.data.make

import java.io.OutputStream
import java.util.Locale

/**
 * Writes a PDF with one JPEG picture per page. The JPEGs go in as they are (`DCTDecode`), one page at a time, so the
 * file is about as big as its pictures and only one picture is ever in memory. (Android's `PdfDocument` can store
 * photos uncompressed instead, which makes files many times larger.)
 *
 * Call [addPage] for each page, then [finish]. The caller closes [out].
 */
class ImagePdfWriter(private val out: OutputStream) {

    private var written = 0L

    /** Where each object starts in the file. Index 0 is unused: PDF counts objects from 1. */
    private val offsets = arrayListOf(0L, 0L, 0L)
    private val pages = mutableListOf<Int>()

    init {
        // The second line's high bytes tell other programs that the file isn't plain text.
        write("%PDF-1.4\n%âãÏÓ\n")
    }

    /** Adds a page showing [jpeg], a colour JPEG of [size] pixels, laid out as [layout]. */
    fun addPage(jpeg: ByteArray, size: PixelSize, layout: PageLayout) {
        val image = startObject()
        write(
            "<< /Type /XObject /Subtype /Image /Width ${size.width} /Height ${size.height} " +
                "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${jpeg.size} >>\nstream\n",
        )
        write(jpeg)
        write("\nendstream\nendobj\n")

        val drawing = "q ${number(layout.width)} 0 0 ${number(layout.height)} ${number(layout.x)} ${number(layout.y)} cm /P Do Q"
        val content = startObject()
        write("<< /Length ${drawing.length} >>\nstream\n$drawing\nendstream\nendobj\n")

        pages += startObject()
        write(
            "<< /Type /Page /Parent $PAGES 0 R /MediaBox [0 0 ${layout.pageWidth} ${layout.pageHeight}] " +
                "/Resources << /XObject << /P $image 0 R >> >> /Contents $content 0 R >>\nendobj\n",
        )
    }

    /** Writes the page list and the cross-reference table that end the file. */
    fun finish() {
        check(pages.isNotEmpty()) { "A PDF needs a page" }
        startObject(CATALOG)
        write("<< /Type /Catalog /Pages $PAGES 0 R >>\nendobj\n")
        startObject(PAGES)
        write("<< /Type /Pages /Count ${pages.size} /Kids [${pages.joinToString(" ") { "$it 0 R" }}] >>\nendobj\n")
        val info = startObject()
        write("<< /Producer (Caden) >>\nendobj\n")

        val table = written
        write("xref\n0 ${offsets.size}\n0000000000 65535 f \n")
        for (index in 1 until offsets.size) write(String.format(Locale.ROOT, "%010d 00000 n \n", offsets[index]))
        write("trailer\n<< /Size ${offsets.size} /Root $CATALOG 0 R /Info $info 0 R >>\nstartxref\n$table\n%%EOF\n")
        out.flush()
    }

    private fun startObject(number: Int = offsets.size): Int {
        if (number == offsets.size) offsets += written else offsets[number] = written
        write("$number 0 obj\n")
        return number
    }

    private fun write(text: String) = write(text.toByteArray(Charsets.ISO_8859_1))

    private fun write(bytes: ByteArray) {
        out.write(bytes)
        written += bytes.size
    }

    private fun number(value: Float): String = String.format(Locale.ROOT, "%.2f", value)

    private companion object {
        const val CATALOG = 1
        const val PAGES = 2
    }
}
