package com.vabxsen.caden.data.files

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.SequenceInputStream
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * Works out a file's [FileKind], in the spec's order:
 * 1. MIME type (from `ContentResolver.getType`, then the sender's intent type),
 * 2. extension of the display name,
 * 3. magic bytes: `%PDF` is a PDF; a ZIP (`PK`) is a .docx, .xlsx, .pptx or EPUB by the parts it holds;
 *    an old Office (CFB) file is a .doc or .xls by its streams. Old PowerPoint files (.ppt) give null.
 *
 * Each step that gives no supported answer falls through to the next. Word files are then checked against
 * their first bytes, since renamed and mislabelled ones are common: a ".doc" that is really a ZIP opens as a
 * .docx, and a ".docx" that is really a CFB file (an old Word file, or a new one with a password) as a .doc.
 * Pure Kotlin, so it is unit-tested on the JVM.
 */
object TypeDetector {

    /** How far into the file to look for the `%PDF-` header (the PDF spec allows leading junk). */
    private const val PDF_HEADER_WINDOW = 1024

    /** Stop scanning a ZIP after this many entries; .docx and .xlsx name their main part early. */
    private const val MAX_ZIP_ENTRIES = 64

    /**
     * An old Office file is read this far to find its streams. Its directory is usually near the start or the
     * end, so a file larger than this that has no type in its name or MIME type may not be recognised.
     */
    private const val MAX_CFB_SNIFF_BYTES = 8 * 1024 * 1024

    private const val CFB_MAGIC_SIZE = 8
    private const val SNIFF_CHUNK = 64 * 1024

    private const val EPUB_MIMETYPE = "application/epub+zip"

    private val PDF_MAGIC = "%PDF-".toByteArray(Charsets.US_ASCII)
    private val ZIP_MAGIC = byteArrayOf(0x50, 0x4B, 0x03, 0x04)

    /** MIME types some apps use that are not in [FileKind.mimeTypes]. */
    private val mimeAliases = mapOf(
        "application/x-pdf" to FileKind.PDF,
        "application/csv" to FileKind.CSV,
        "text/x-csv" to FileKind.CSV,
    )

    /**
     * @param mimeTypes candidate MIME types, most trusted first (null entries are skipped).
     * @param displayName the file's display name, for its extension.
     * @param openStream opens the file's bytes: for sniffing if steps 1 and 2 fail, and to check Word files.
     * @return the kind, or null if Caden can't open this file.
     */
    fun detect(
        mimeTypes: List<String?>,
        displayName: String?,
        openStream: () -> InputStream?,
    ): FileKind? {
        val fromMime = mimeTypes.firstNotNullOfOrNull { kindForMime(it) }
        val fromName = kindForName(displayName)
        val kind = combine(fromMime, fromName) ?: return try {
            openStream()?.use { sniff(it) }
        } catch (_: IOException) {
            null
        }
        return if (kind.group == FileKind.DOCX) checkWordFamily(kind, openStream) else kind
    }

    /** Steps 1 and 2 together: the MIME type wins, except where the extension is known to be more exact. */
    internal fun combine(fromMime: FileKind?, fromName: FileKind?): FileKind? = when {
        fromMime == null -> fromName
        fromName == null -> fromMime
        // Many apps label .csv files as text/plain, and Windows labels them as Excel files.
        fromName == FileKind.CSV && (fromMime == FileKind.TXT || fromMime == FileKind.XLS) -> FileKind.CSV
        // "application/msword" on a .docx, or the Excel type on a .xlsx: the extension says which generation.
        fromMime.group == fromName.group -> fromName
        else -> fromMime
    }

    /** A Word file is a .docx if it is a ZIP and a .doc if it is a CFB file, whatever it is called. */
    private fun checkWordFamily(kind: FileKind, openStream: () -> InputStream?): FileKind {
        val head = ByteArray(CFB_MAGIC_SIZE)
        val read = try {
            openStream()?.use { it.readUpTo(head) } ?: return kind
        } catch (_: IOException) {
            return kind
        }
        return when {
            head.startsWith(ZIP_MAGIC, read) -> FileKind.DOCX
            Cfb.isCfb(head, read) -> FileKind.DOC
            else -> kind
        }
    }

    /** Step 1. Ignores parameters (`; charset=utf-8`) and case. */
    fun kindForMime(mimeType: String?): FileKind? {
        val normalized = mimeType
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase(Locale.ROOT)
            ?.takeIf { it.isNotEmpty() }
            ?: return null
        return FileKind.entries.firstOrNull { normalized in it.mimeTypes } ?: mimeAliases[normalized]
    }

    /** Step 2. */
    fun kindForName(displayName: String?): FileKind? {
        val extension = displayName
            ?.substringAfterLast('/')
            ?.substringAfterLast('.', missingDelimiterValue = "")
            ?.trim()
            ?.lowercase(Locale.ROOT)
            ?.takeIf { it.isNotEmpty() }
            ?: return null
        return FileKind.entries.firstOrNull { extension in it.extensions }
    }

    /** Step 3. Reads at most the first few KB, plus ZIP entry headers when the file is a ZIP. */
    fun sniff(input: InputStream): FileKind? {
        val head = ByteArray(PDF_HEADER_WINDOW)
        val read = input.readUpTo(head)
        if (read <= 0) return null
        if (head.startsWith(ZIP_MAGIC, read)) {
            val whole = SequenceInputStream(ByteArrayInputStream(head, 0, read), input)
            return zipKind(whole)
        }
        if (Cfb.isCfb(head, read)) return cfbKind(head, read, input)
        if (head.indexOf(PDF_MAGIC, read) >= 0) return FileKind.PDF
        return null
    }

    /** By the streams inside: "WordDocument" is Word, "Workbook" (or "Book", Excel 5/95) is Excel. */
    private fun cfbKind(head: ByteArray, headLength: Int, rest: InputStream): FileKind? {
        // Grows as it reads, so a small file costs a small buffer.
        val bytes = ByteArrayOutputStream(SNIFF_CHUNK)
        bytes.write(head, 0, headLength)
        val chunk = ByteArray(SNIFF_CHUNK)
        while (bytes.size() < MAX_CFB_SNIFF_BYTES) {
            val n = rest.read(chunk, 0, minOf(chunk.size, MAX_CFB_SNIFF_BYTES - bytes.size()))
            if (n < 0) break
            bytes.write(chunk, 0, n)
        }
        val streams = Cfb.parse(bytes.toByteArray())?.streamNames ?: return null
        return when {
            "WordDocument" in streams -> FileKind.DOC
            "Workbook" in streams || "Book" in streams -> FileKind.XLS
            else -> null
        }
    }

    private fun zipKind(input: InputStream): FileKind? = try {
        ZipInputStream(input).use { zip ->
            var result: FileKind? = null
            var entries = 0
            while (result == null && entries < MAX_ZIP_ENTRIES) {
                val entry = zip.nextEntry ?: break
                result = when (entry.name.trimStart('/')) {
                    "word/document.xml" -> FileKind.DOCX
                    "xl/workbook.xml" -> FileKind.XLSX
                    "ppt/presentation.xml" -> FileKind.PPTX
                    "META-INF/container.xml" -> FileKind.EPUB
                    // An EPUB starts with a "mimetype" file holding its type.
                    "mimetype" -> FileKind.EPUB.takeIf { zip.readAscii(EPUB_MIMETYPE.length + 2).trim() == EPUB_MIMETYPE }
                    else -> null
                }
                entries++
            }
            result
        }
    } catch (_: IOException) {
        // Truncated or damaged ZIP.
        null
    } catch (_: IllegalArgumentException) {
        // Malformed entry names.
        null
    }

    private fun InputStream.readAscii(max: Int): String {
        val bytes = ByteArray(max)
        return String(bytes, 0, readUpTo(bytes), Charsets.US_ASCII)
    }

    /** Fills [buffer] until it is full or the stream ends; returns how many bytes were read. */
    private fun InputStream.readUpTo(buffer: ByteArray): Int {
        var total = 0
        while (total < buffer.size) {
            val n = read(buffer, total, buffer.size - total)
            if (n < 0) break
            total += n
        }
        return total
    }

    private fun ByteArray.startsWith(prefix: ByteArray, length: Int): Boolean =
        length >= prefix.size && prefix.indices.all { this[it] == prefix[it] }

    private fun ByteArray.indexOf(needle: ByteArray, length: Int): Int {
        outer@ for (start in 0..(length - needle.size)) {
            for (i in needle.indices) {
                if (this[start + i] != needle[i]) continue@outer
            }
            return start
        }
        return -1
    }
}
