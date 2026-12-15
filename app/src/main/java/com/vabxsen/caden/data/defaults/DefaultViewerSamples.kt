package com.vabxsen.caden.data.defaults

import com.vabxsen.caden.data.files.FileKind
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Tiny sample files for "Make Caden the default". Android only shows its "Open with" box (with "Always") when a
 * real file is opened, so Settings opens one of these. Caden closes it straight away; if the user picks another
 * app instead, that app shows a short note rather than an error. PDFs are drawn by the repository, which needs
 * Android's graphics; everything else is plain bytes so it can be unit-tested.
 */
internal object DefaultViewerSamples {

    /** Folder in `cacheDir`, and the FileProvider path name that serves it (see `res/xml/file_paths.xml`). */
    const val FOLDER = "default-viewer"

    fun fileName(kind: FileKind): String = "caden-sample.${kind.extensions.first()}"

    /** The sample for every type except PDF. */
    fun bytes(kind: FileKind, text: String): ByteArray = when (kind) {
        FileKind.TXT -> "$text\n".toByteArray(Charsets.UTF_8)
        FileKind.CSV -> "\"${text.replace("\"", "\"\"")}\"\n".toByteArray(Charsets.UTF_8)
        FileKind.DOCX -> word(text)
        FileKind.XLSX -> sheet(text)
        FileKind.PDF -> error("PDF samples are drawn by DefaultViewerRepository")
        FileKind.DOC, FileKind.XLS, FileKind.PPTX, FileKind.EPUB -> error("$kind is not in FileKind.defaultViewerKinds")
    }

    /** The smallest Word file: one paragraph. */
    private fun word(text: String): ByteArray = zip(
        "[Content_Types].xml" to XML_HEADER +
            """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""" +
            """<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""" +
            """<Default Extension="xml" ContentType="application/xml"/>""" +
            """<Override PartName="/word/document.xml" """ +
            """ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>""" +
            "</Types>",
        "_rels/.rels" to relationships("officeDocument", "word/document.xml"),
        "word/document.xml" to XML_HEADER +
            """<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">""" +
            "<w:body><w:p><w:r><w:t>${escapeXml(text)}</w:t></w:r></w:p></w:body></w:document>",
    )

    /** The smallest Excel file: one sheet with the note in A1. */
    private fun sheet(text: String): ByteArray = zip(
        "[Content_Types].xml" to XML_HEADER +
            """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""" +
            """<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""" +
            """<Default Extension="xml" ContentType="application/xml"/>""" +
            """<Override PartName="/xl/workbook.xml" """ +
            """ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""" +
            """<Override PartName="/xl/worksheets/sheet1.xml" """ +
            """ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""" +
            "</Types>",
        "_rels/.rels" to relationships("officeDocument", "xl/workbook.xml"),
        "xl/workbook.xml" to XML_HEADER +
            """<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" """ +
            """xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""" +
            """<sheets><sheet name="Caden" sheetId="1" r:id="rId1"/></sheets></workbook>""",
        "xl/_rels/workbook.xml.rels" to relationships("worksheet", "worksheets/sheet1.xml"),
        "xl/worksheets/sheet1.xml" to XML_HEADER +
            """<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""" +
            """<sheetData><row r="1"><c r="A1" t="inlineStr"><is><t>${escapeXml(text)}</t></is></c></row>""" +
            "</sheetData></worksheet>",
    )

    private fun relationships(type: String, target: String): String = XML_HEADER +
        """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
        """<Relationship Id="rId1" """ +
        """Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/$type" Target="$target"/>""" +
        "</Relationships>"

    private fun zip(vararg entries: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, content) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    fun escapeXml(text: String): String = buildString(text.length) {
        for (c in text) {
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> append(c)
            }
        }
    }

    private const val XML_HEADER = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>"""
}
