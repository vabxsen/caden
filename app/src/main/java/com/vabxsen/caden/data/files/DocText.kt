package com.vabxsen.caden.data.files

import java.nio.charset.Charset

/**
 * The text of an old Word file (.doc), for "Showing text only". There is no offline renderer good enough to
 * lay these out, so Caden reads the main document text from the piece table ([MS-DOC]) and drops layout,
 * pictures, headers, footnotes and comments.
 *
 * Word 97 to 2003 files and fast-saved Word 6 and 95 files are read through their piece table; Word 6 and 95
 * files saved in full keep their text in one run. Word 6 and 95 text is in the Windows code page of the file's
 * language. Pure Kotlin, unit-tested on the JVM.
 */
object DocText {

    /** Text past this many characters is cut off (the text viewer's own limit is about the same). */
    const val MAX_CHARS = 5_000_000

    /** The text, and whether it was cut off at [MAX_CHARS]. */
    class Result(val text: String, val truncated: Boolean)

    private const val WORD97_IDENT = 0xA5EC
    private const val WORD6_IDENT = 0xA5DC
    private const val FLAG_COMPLEX = 0x0004
    private const val FLAG_ENCRYPTED = 0x0100
    private const val FLAG_TABLE_1 = 0x0200

    /** Word 95 is nFib 104; Word 97 and later are 193 and up. */
    private const val LAST_WORD95_NFIB = 0x69

    /** Pair 33 of FibRgFcLcb97 is fcClx / lcbClx. */
    private const val CLX_PAIR = 33

    private const val CLX_PRC = 0x01
    private const val CLX_PCDT = 0x02
    private const val PCD_SIZE = 8
    private const val COMPRESSED_BIT = 0x40000000
    private const val FC_MASK = 0x3FFFFFFF

    // Word 6 and 95 FIB fields. The Clx (piece table) lives in the WordDocument stream itself.
    private const val W6_LID = 0x06
    private const val W6_FC_MIN = 0x18
    private const val W6_CCP_TEXT = 0x34
    private const val W6_FC_CLX = 0x160
    private const val W6_LCB_CLX = 0x164

    private val cp1252: Charset = Charset.forName("windows-1252")

    /**
     * Reads the text of [cfb]. Fails with [FileError.PasswordProtected] for an encrypted file, and with
     * [FileError.Unsupported] for anything that isn't a Word file it can read.
     */
    fun extract(cfb: Cfb): FileResult<Result> {
        val word = cfb.stream("WordDocument") ?: return FileResult.Failure(
            // A .docx saved with a password is a CFB file holding the encrypted package.
            if ("EncryptedPackage" in cfb.streamNames) FileError.PasswordProtected else FileError.Unsupported,
        )
        if (word.size < 0x20) return FileResult.Failure(FileError.Corrupt)
        val ident = Cfb.u16(word, 0)
        if (ident != WORD97_IDENT && ident != WORD6_IDENT) return FileResult.Failure(FileError.Corrupt)
        val nFib = Cfb.u16(word, 0x02)
        val flags = Cfb.u16(word, 0x0A)
        if (flags and FLAG_ENCRYPTED != 0) return FileResult.Failure(FileError.PasswordProtected)
        val raw = if (nFib <= LAST_WORD95_NFIB) {
            word6Text(word, complex = flags and FLAG_COMPLEX != 0)
        } else {
            val table = cfb.stream(if (flags and FLAG_TABLE_1 != 0) "1Table" else "0Table")
                ?: return FileResult.Failure(FileError.Corrupt)
            word97Text(word, table)
        } ?: return FileResult.Failure(FileError.Corrupt)
        val cleaned = clean(raw)
        // Reading stops one character past the limit, so a longer raw text means the file goes on.
        return FileResult.Success(Result(cleaned.text, cleaned.truncated || raw.length > MAX_CHARS))
    }

    /**
     * Word 6 and 95: one byte per character. Saved in full, the main text sits in one run from fcMin; fast
     * saved ([complex]), it is gathered piece by piece like Word 97's.
     */
    private fun word6Text(word: ByteArray, complex: Boolean): String? {
        if (word.size < W6_CCP_TEXT + 4) return null
        val charset = charsetFor(Cfb.u16(word, W6_LID))
        val ccpText = Cfb.i32(word, W6_CCP_TEXT)
        if (ccpText < 0) return null
        val wanted = minOf(ccpText, MAX_CHARS + 1)
        if (!complex) {
            val start = Cfb.i32(word, W6_FC_MIN)
            if (start < 0 || start > word.size) return null
            val end = minOf(word.size.toLong(), start.toLong() + wanted).toInt()
            return String(word, start, end - start, charset)
        }
        if (word.size < W6_LCB_CLX + 4) return null
        return pieceText(word, Cfb.i32(word, W6_FC_CLX), Cfb.i32(word, W6_LCB_CLX), wanted) { fc, chars ->
            if (fc < 0 || fc.toLong() + chars > word.size) null else String(word, fc, chars, charset)
        }
    }

    /** Word 97 and later: the main text is CPs 0 to ccpText, gathered piece by piece. */
    private fun word97Text(word: ByteArray, table: ByteArray): String? {
        // FibBase (32 bytes), then csw + fibRgW, cslw + fibRgLw, cbRgFcLcb + fibRgFcLcb.
        var at = 0x20
        if (word.size < at + 2) return null
        val csw = Cfb.u16(word, at)
        at += 2 + csw * 2
        if (word.size < at + 2) return null
        val cslw = Cfb.u16(word, at)
        val rgLw = at + 2
        if (cslw < 4 || word.size < rgLw + cslw * 4 + 2) return null
        val ccpText = Cfb.i32(word, rgLw + 3 * 4)
        at = rgLw + cslw * 4
        val pairs = Cfb.u16(word, at)
        val rgFcLcb = at + 2
        if (pairs <= CLX_PAIR || word.size < rgFcLcb + (CLX_PAIR + 1) * 8) return null
        val fcClx = Cfb.i32(word, rgFcLcb + CLX_PAIR * 8)
        val lcbClx = Cfb.i32(word, rgFcLcb + CLX_PAIR * 8 + 4)
        if (ccpText < 0) return null
        return pieceText(table, fcClx, lcbClx, minOf(ccpText, MAX_CHARS + 1)) { fcValue, chars ->
            // A compressed piece is cp1252 at half the offset; the rest is UTF-16.
            val fc = fcValue and FC_MASK
            when {
                fcValue and COMPRESSED_BIT != 0 ->
                    if (fc / 2 + chars.toLong() > word.size) null else String(word, fc / 2, chars, cp1252)
                fc + chars * 2L > word.size -> null
                else -> String(word, fc, chars * 2, Charsets.UTF_16LE)
            }
        }
    }

    /**
     * The first [wanted] characters of the text, through the piece table in the Clx at [fcClx] in [table].
     * [read] turns a piece's file offset (as stored) and character count into its text, or null if it's broken.
     */
    private inline fun pieceText(
        table: ByteArray,
        fcClx: Int,
        lcbClx: Int,
        wanted: Int,
        read: (fc: Int, chars: Int) -> String?,
    ): String? {
        if (fcClx < 0 || lcbClx <= 0 || fcClx.toLong() + lcbClx > table.size) return null
        // The Clx: formatting blocks (Prc) to skip, then the piece table (Pcdt).
        var p = fcClx
        val clxEnd = fcClx + lcbClx
        while (p < clxEnd && table[p].toInt() == CLX_PRC) {
            if (p + 3 > clxEnd) return null
            val cb = (Cfb.u16(table, p + 1).toShort()).toInt()
            if (cb < 0) return null
            p += 3 + cb
        }
        if (p + 5 > clxEnd || table[p].toInt() != CLX_PCDT) return null
        val lcb = Cfb.i32(table, p + 1)
        val plc = p + 5
        if (lcb < 4 + 12 || plc.toLong() + lcb > clxEnd) return null
        val pieces = (lcb - 4) / (4 + PCD_SIZE)
        val pcds = plc + (pieces + 1) * 4

        val out = StringBuilder(minOf(wanted, 1 shl 16))
        for (i in 0 until pieces) {
            if (out.length >= wanted) break
            val cpStart = Cfb.i32(table, plc + i * 4)
            val cpEnd = Cfb.i32(table, plc + (i + 1) * 4)
            if (cpStart < 0 || cpEnd < cpStart) return null
            if (cpStart >= wanted) break
            val chars = minOf(cpEnd, wanted) - cpStart
            out.append(read(Cfb.i32(table, pcds + i * PCD_SIZE + 2), chars) ?: return null)
        }
        return out.toString()
    }

    /**
     * The Windows code page Word 6 and 95 used for a file in language [lid] (its primary language is the low
     * 10 bits). Chinese, Japanese and Korean files, which mix one- and two-byte characters, fall back to cp1252.
     */
    internal fun charsetFor(lid: Int): Charset {
        val name = when (lid and 0x3FF) {
            // Bulgarian, Russian, Ukrainian, Belarusian, Macedonian, Kazakh; Serbian in Cyrillic.
            0x02, 0x19, 0x22, 0x23, 0x2F, 0x3F -> "windows-1251"
            0x1A -> if (lid == 0x0C1A) "windows-1251" else "windows-1250"
            // Czech, Hungarian, Polish, Romanian, Slovak, Albanian, Slovenian.
            0x05, 0x0E, 0x15, 0x18, 0x1B, 0x1C, 0x24 -> "windows-1250"
            0x08 -> "windows-1253"
            0x1F -> "windows-1254"
            0x0D -> "windows-1255"
            // Arabic, Urdu, Farsi.
            0x01, 0x20, 0x29 -> "windows-1256"
            // Estonian, Latvian, Lithuanian.
            0x25, 0x26, 0x27 -> "windows-1257"
            0x2A -> "windows-1258"
            0x1E -> "windows-874"
            else -> return cp1252
        }
        return runCatching { Charset.forName(name) }.getOrDefault(cp1252)
    }

    /**
     * Turns Word's control characters into plain text: paragraph and line breaks become new lines, table cells
     * tabs, and table rows new lines. Field codes (`HYPERLINK "…"`, `PAGE`) are dropped and their results kept.
     */
    internal fun clean(raw: String): Result {
        val out = StringBuilder(raw.length)
        // Nested fields: each level is true while in its code part (before the separator).
        val fields = ArrayList<Boolean>()
        var inCode = 0
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            when (c.code) {
                0x13 -> {
                    fields += true
                    inCode++
                }
                0x14 -> if (fields.isNotEmpty() && fields.last()) {
                    fields[fields.size - 1] = false
                    inCode--
                }
                0x15 -> if (fields.isNotEmpty()) {
                    if (fields.removeAt(fields.size - 1)) inCode--
                }
                else -> if (inCode == 0) {
                    when (c.code) {
                        0x0D, 0x0B, 0x0C -> out.append('\n')
                        // A cell ends with 0x07; the end of a row adds one more.
                        0x07 -> if (i + 1 < raw.length && raw[i + 1].code == 0x07) {
                            out.append('\n')
                            i++
                        } else {
                            out.append('\t')
                        }
                        0x09 -> out.append('\t')
                        0x1E -> out.append('-')
                        // Optional hyphens, pictures, drawn objects, note and comment marks: nothing to read.
                        else -> if (c.code >= 0x20) out.append(c)
                    }
                }
            }
            i++
        }
        // Word ends the text with a paragraph mark.
        while (out.isNotEmpty() && out.last() == '\n') out.setLength(out.length - 1)
        val truncated = out.length > MAX_CHARS
        if (truncated) out.setLength(MAX_CHARS)
        return Result(out.toString(), truncated)
    }
}
