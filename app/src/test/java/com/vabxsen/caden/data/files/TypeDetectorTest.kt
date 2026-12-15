package com.vabxsen.caden.data.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class TypeDetectorTest {

    // --- Step 1: MIME type ---

    @Test
    fun mime_mapsEverySupportedType() {
        assertEquals(FileKind.PDF, TypeDetector.kindForMime("application/pdf"))
        assertEquals(
            FileKind.DOCX,
            TypeDetector.kindForMime("application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
        )
        assertEquals(
            FileKind.XLSX,
            TypeDetector.kindForMime("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
        )
        assertEquals(FileKind.CSV, TypeDetector.kindForMime("text/csv"))
        assertEquals(FileKind.CSV, TypeDetector.kindForMime("text/comma-separated-values"))
        assertEquals(FileKind.TXT, TypeDetector.kindForMime("text/plain"))
        assertEquals(FileKind.DOC, TypeDetector.kindForMime("application/msword"))
        assertEquals(FileKind.XLS, TypeDetector.kindForMime("application/vnd.ms-excel"))
        assertEquals(
            FileKind.PPTX,
            TypeDetector.kindForMime("application/vnd.openxmlformats-officedocument.presentationml.presentation"),
        )
        assertEquals(FileKind.EPUB, TypeDetector.kindForMime("application/epub+zip"))
    }

    @Test
    fun mime_ignoresCaseParametersAndWhitespace() {
        assertEquals(FileKind.TXT, TypeDetector.kindForMime(" Text/Plain; charset=UTF-8 "))
        assertEquals(FileKind.PDF, TypeDetector.kindForMime("APPLICATION/PDF"))
    }

    @Test
    fun mime_knowsCommonAliases() {
        assertEquals(FileKind.PDF, TypeDetector.kindForMime("application/x-pdf"))
        assertEquals(FileKind.CSV, TypeDetector.kindForMime("text/x-csv"))
    }

    @Test
    fun mime_returnsNullForGenericOrUnsupportedTypes() {
        assertNull(TypeDetector.kindForMime(null))
        assertNull(TypeDetector.kindForMime(""))
        assertNull(TypeDetector.kindForMime("application/octet-stream"))
        // Old PowerPoint files can't be opened.
        assertNull(TypeDetector.kindForMime("application/vnd.ms-powerpoint"))
        assertNull(TypeDetector.kindForMime("*/*"))
    }

    // --- Step 2: extension ---

    @Test
    fun name_mapsExtensionsCaseInsensitively() {
        assertEquals(FileKind.PDF, TypeDetector.kindForName("Report.PDF"))
        assertEquals(FileKind.DOCX, TypeDetector.kindForName("letter.docx"))
        assertEquals(FileKind.XLSX, TypeDetector.kindForName("budget 2026.xlsx"))
        assertEquals(FileKind.CSV, TypeDetector.kindForName("export.csv"))
        assertEquals(FileKind.TXT, TypeDetector.kindForName("notes.txt"))
        assertEquals(FileKind.PDF, TypeDetector.kindForName("archive.tar.pdf"))
        assertEquals(FileKind.DOC, TypeDetector.kindForName("old.DOC"))
        assertEquals(FileKind.XLS, TypeDetector.kindForName("old.xls"))
        assertEquals(FileKind.PPTX, TypeDetector.kindForName("slides.pptx"))
        assertEquals(FileKind.EPUB, TypeDetector.kindForName("novel.epub"))
    }

    @Test
    fun name_returnsNullWithoutASupportedExtension() {
        assertNull(TypeDetector.kindForName(null))
        assertNull(TypeDetector.kindForName("README"))
        assertNull(TypeDetector.kindForName("trailing."))
        assertNull(TypeDetector.kindForName("old.ppt"))
        assertNull(TypeDetector.kindForName("photo.jpg"))
        // A dot in a folder name is not an extension.
        assertNull(TypeDetector.kindForName("v1.pdf/file"))
    }

    // --- Step 3: magic bytes ---

    @Test
    fun sniff_pdfHeader() {
        assertEquals(FileKind.PDF, TypeDetector.sniff(stream("%PDF-1.7\n%âãÏÓ\n1 0 obj")))
    }

    @Test
    fun sniff_pdfHeaderAfterLeadingJunk() {
        assertEquals(FileKind.PDF, TypeDetector.sniff(stream("\u0000\u0000junk%PDF-1.4\n")))
    }

    @Test
    fun sniff_docxAndXlsxByZipContents() {
        val docx = zip("[Content_Types].xml", "_rels/.rels", "word/document.xml", "word/styles.xml")
        val xlsx = zip("[Content_Types].xml", "_rels/.rels", "xl/workbook.xml", "xl/worksheets/sheet1.xml")
        assertEquals(FileKind.DOCX, TypeDetector.sniff(ByteArrayInputStream(docx)))
        assertEquals(FileKind.XLSX, TypeDetector.sniff(ByteArrayInputStream(xlsx)))
    }

    @Test
    fun sniff_pptxAndEpubByZipContents() {
        val pptx = zip("[Content_Types].xml", "_rels/.rels", "ppt/presentation.xml", "ppt/slides/slide1.xml")
        assertEquals(FileKind.PPTX, TypeDetector.sniff(ByteArrayInputStream(pptx)))
        // An EPUB starts with its "mimetype" file; one without it still has META-INF/container.xml.
        val epub = zipWith("mimetype" to "application/epub+zip", "OEBPS/content.opf" to "<package/>")
        assertEquals(FileKind.EPUB, TypeDetector.sniff(ByteArrayInputStream(epub)))
        assertEquals(FileKind.EPUB, TypeDetector.sniff(ByteArrayInputStream(zip("META-INF/container.xml", "a.opf"))))
    }

    @Test
    fun sniff_otherZipsAreUnsupported() {
        assertNull(TypeDetector.sniff(ByteArrayInputStream(zip("photo.jpg"))))
        // An OpenDocument file also starts with "mimetype", with another type in it.
        val odt = zipWith("mimetype" to "application/vnd.oasis.opendocument.text", "content.xml" to "<x/>")
        assertNull(TypeDetector.sniff(ByteArrayInputStream(odt)))
    }

    @Test
    fun sniff_oldOfficeFilesByTheirStreams() {
        val doc = CfbBuilder.build(mapOf("WordDocument" to ByteArray(600), "1Table" to ByteArray(80)))
        val xls = CfbBuilder.build(mapOf("Workbook" to ByteArray(5000)))
        val xls95 = CfbBuilder.build(mapOf("Book" to ByteArray(100)))
        val ppt = CfbBuilder.build(mapOf("PowerPoint Document" to ByteArray(100), "Current User" to ByteArray(20)))
        val lockedDocx = CfbBuilder.build(mapOf("EncryptionInfo" to ByteArray(8), "EncryptedPackage" to ByteArray(64)))
        assertEquals(FileKind.DOC, TypeDetector.sniff(ByteArrayInputStream(doc)))
        assertEquals(FileKind.XLS, TypeDetector.sniff(ByteArrayInputStream(xls)))
        assertEquals(FileKind.XLS, TypeDetector.sniff(ByteArrayInputStream(xls95)))
        assertNull(TypeDetector.sniff(ByteArrayInputStream(ppt)))
        assertNull(TypeDetector.sniff(ByteArrayInputStream(lockedDocx)))
    }

    @Test
    fun sniff_truncatedZipIsNotACrash() {
        val docx = zip("[Content_Types].xml", "word/document.xml")
        assertNull(TypeDetector.sniff(ByteArrayInputStream(docx.copyOf(12))))
    }

    @Test
    fun sniff_unknownOrEmptyBytes() {
        // Old binary Office (OLE2) files.
        val ole = byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0xA1.toByte(), 0xB1.toByte())
        assertNull(TypeDetector.sniff(ByteArrayInputStream(ole)))
        assertNull(TypeDetector.sniff(ByteArrayInputStream(ByteArray(0))))
        assertNull(TypeDetector.sniff(stream("%PD")))
    }

    // --- The whole chain, in the spec's order ---

    @Test
    fun detect_mimeWinsOverExtension() {
        val opened = OpenCounter(stream("%PDF-1.4"))
        assertEquals(FileKind.PDF, TypeDetector.detect(listOf("application/pdf"), "scan.txt", opened::open))
        assertFalse("bytes are only read when MIME and name fail", opened.wasOpened)
    }

    @Test
    fun detect_fallsBackToTheSendersMimeType() {
        assertEquals(FileKind.PDF, TypeDetector.detect(listOf(null, "application/pdf"), null) { null })
        assertEquals(FileKind.PDF, TypeDetector.detect(listOf("application/octet-stream", "application/pdf"), null) { null })
    }

    @Test
    fun detect_extensionWhenMimeIsGenericOrWrong() {
        assertEquals(FileKind.DOCX, TypeDetector.detect(listOf("application/octet-stream"), "cv.docx") { null })
        // Windows-made CSV files are often labelled as Excel.
        assertEquals(FileKind.CSV, TypeDetector.detect(listOf("application/vnd.ms-excel"), "data.csv") { null })
    }

    @Test
    fun detect_csvLabelledAsPlainTextIsCsv() {
        assertEquals(FileKind.CSV, TypeDetector.detect(listOf("text/plain"), "data.csv") { null })
        assertEquals(FileKind.TXT, TypeDetector.detect(listOf("text/plain"), "notes.txt") { null })
    }

    @Test
    fun detect_magicBytesLast() {
        val opened = OpenCounter(ByteArrayInputStream(zip("xl/workbook.xml")))
        assertEquals(FileKind.XLSX, TypeDetector.detect(listOf("application/octet-stream"), "download", opened::open))
        assertTrue(opened.wasOpened)
        assertTrue("the stream is closed after sniffing", opened.wasClosed)
    }

    @Test
    fun detect_extensionPicksTheGenerationWithinAFamily() {
        assertEquals(FileKind.XLSX, TypeDetector.detect(listOf("application/vnd.ms-excel"), "book.xlsx") { null })
        assertEquals(
            FileKind.XLS,
            TypeDetector.detect(listOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"), "old.xls") { null },
        )
        // Different families: the MIME type still wins.
        assertEquals(FileKind.PDF, TypeDetector.detect(listOf("application/pdf"), "scan.xls") { null })
    }

    @Test
    fun detect_wordFilesAreCheckedAgainstTheirBytes() {
        val cfb = CfbBuilder.build(mapOf("WordDocument" to ByteArray(600)))
        val docx = zip("word/document.xml")
        // A .docx called .doc, and a .doc called .docx.
        assertEquals(FileKind.DOCX, TypeDetector.detect(listOf("application/msword"), "renamed.doc") { ByteArrayInputStream(docx) })
        assertEquals(FileKind.DOC, TypeDetector.detect(listOf(null), "renamed.docx") { ByteArrayInputStream(cfb) })
        // Bytes that are neither keep the type from the name.
        assertEquals(FileKind.DOC, TypeDetector.detect(listOf("application/msword"), "old.doc") { stream("ÐÏ") })
        assertEquals(FileKind.DOCX, TypeDetector.detect(emptyList(), "cv.docx") { null })
    }

    @Test
    fun detect_unsupportedWhenNothingMatches() {
        val ppt = CfbBuilder.build(mapOf("PowerPoint Document" to ByteArray(100)))
        assertNull(TypeDetector.detect(listOf("application/vnd.ms-powerpoint"), "old.ppt") { ByteArrayInputStream(ppt) })
        assertNull(TypeDetector.detect(listOf("application/octet-stream"), "attachment") { ByteArrayInputStream(ppt) })
        assertNull(TypeDetector.detect(emptyList(), null) { null })
    }

    @Test
    fun detect_readErrorsMeanUnknownNotACrash() {
        val failing = object : InputStream() {
            override fun read(): Int = throw IOException("gone")
        }
        assertNull(TypeDetector.detect(listOf(null), "file") { failing })
    }

    private fun stream(text: String): InputStream = ByteArrayInputStream(text.toByteArray(Charsets.ISO_8859_1))

    private fun zip(vararg names: String): ByteArray = zipWith(*names.map { it to "<x/>" }.toTypedArray())

    private fun zipWith(vararg entries: Pair<String, String>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            entries.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
        }
        return bytes.toByteArray()
    }

    /** Records whether the detector opened (and closed) the file. */
    private class OpenCounter(private val delegate: InputStream) {
        var wasOpened = false
            private set
        var wasClosed = false
            private set

        fun open(): InputStream {
            wasOpened = true
            return object : InputStream() {
                override fun read(): Int = delegate.read()
                override fun read(b: ByteArray, off: Int, len: Int): Int = delegate.read(b, off, len)
                override fun close() {
                    wasClosed = true
                }
            }
        }
    }
}
