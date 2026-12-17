package com.vabxsen.caden.data.files.pdf

import java.nio.ByteBuffer

/** Reading a PDF's outline (see [PdfNavigation]), and its text strings. */
object PdfOutline {

    /**
     * The outline of the PDF in [data], with [password] if it needs one; pages past [pageCount] count as none.
     * Empty if the file has no outline or can't be read. Whatever was read before a problem is kept.
     */
    fun read(data: ByteBuffer, password: String? = null, pageCount: Int = Int.MAX_VALUE): List<PdfOutlineEntry> =
        PdfNavigation.open(data, password, pageCount)?.outline().orEmpty()

    /**
     * A PDF text string as text: UTF-16 with a byte-order mark, UTF-8 with one (PDF 2.0), else PDFDocEncoding.
     * Line breaks and tabs become spaces, runs of spaces one space, and language tags (ESC ... ESC) go.
     */
    internal fun decodeText(value: Any?): String {
        val bytes = (value as? PdfString)?.bytes ?: return ""
        val text = when {
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() ->
                String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() ->
                String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() ->
                String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
            else -> buildString(bytes.size) { bytes.forEach { append(pdfDocChar(it.toInt() and 0xFF)) } }
        }
        val out = StringBuilder(text.length)
        var inTag = false
        var space = false
        for (c in text) {
            when {
                c == '\u001B' -> inTag = !inTag
                inTag -> Unit
                c.isWhitespace() || c < ' ' || c == ' ' -> space = out.isNotEmpty()
                else -> {
                    if (space) out.append(' ')
                    space = false
                    out.append(c)
                }
            }
        }
        return out.toString()
    }

    /** PDFDocEncoding: Latin-1, except for the characters below 0x20 and in 0x80 to 0xA0 that it redefines. */
    private fun pdfDocChar(code: Int): Char = when (code) {
        in 0x18..0x1F -> PDF_DOC_LOW[code - 0x18]
        in 0x80..0xA0 -> PDF_DOC_HIGH[code - 0x80]
        else -> code.toChar()
    }

    private const val PDF_DOC_LOW = "˘ˇˆ˙˝˛˚˜"
    private const val PDF_DOC_HIGH =
        "•†‡…—–ƒ⁄‹›−‰„“”‘" +
            "’‚™ﬁﬂŁŒŠŸŽıłœšž�€"
}
