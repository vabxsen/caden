package com.vabxsen.caden.data.files

import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.io.SequenceInputStream
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * Works out a file's [FileKind], in the spec's order:
 * 1. MIME type (from `ContentResolver.getType`, then the sender's intent type),
 * 2. extension of the display name,
 * 3. magic bytes: `%PDF` is a PDF; a ZIP (`PK`) is a .docx if it holds `word/document.xml` and an
 *    .xlsx if it holds `xl/workbook.xml`.
 *
 * Each step that gives no supported answer falls through to the next. Pure Kotlin, so it is unit-tested
 * on the JVM.
 */
object TypeDetector {

    /** How far into the file to look for the `%PDF-` header (the PDF spec allows leading junk). */
    private const val PDF_HEADER_WINDOW = 1024

    /** Stop scanning a ZIP after this many entries; .docx and .xlsx name their main part early. */
    private const val MAX_ZIP_ENTRIES = 64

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
     * @param openStream opens the file's bytes for sniffing; called only if steps 1 and 2 fail.
     * @return the kind, or null if Caden can't open this file.
     */
    fun detect(
        mimeTypes: List<String?>,
        displayName: String?,
        openStream: () -> InputStream?,
    ): FileKind? {
        val fromMime = mimeTypes.firstNotNullOfOrNull { kindForMime(it) }
        val fromName = kindForName(displayName)
        // Many apps label .csv files as text/plain; the extension is the better hint there.
        if (fromMime == FileKind.TXT && fromName == FileKind.CSV) return FileKind.CSV
        if (fromMime != null) return fromMime
        if (fromName != null) return fromName
        return try {
            openStream()?.use { sniff(it) }
        } catch (_: IOException) {
            null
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
        if (head.indexOf(PDF_MAGIC, read) >= 0) return FileKind.PDF
        return null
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
