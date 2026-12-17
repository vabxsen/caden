package com.vabxsen.caden.data.files.pdf

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

/*
 * PDF objects as the outline reader sees them. Integers are Long, reals Double, booleans Boolean, null is
 * null, arrays List<Any?> and dictionaries Map<String, Any?> keyed by name without the slash.
 */

/** A name, such as `/Type`, without its slash. */
internal data class PdfName(val name: String)

/** A string's raw bytes (decrypted once the file's security handler has run). */
internal class PdfString(val bytes: ByteArray)

/** A reference to an indirect object: `12 0 R`. */
internal data class PdfRef(val num: Int, val gen: Int)

/** A stream: its dictionary and where its (still encoded) data lies in the file. */
internal class PdfStream(
    val dict: Map<String, Any?>,
    val start: Int,
    val length: Int,
    val num: Int,
    val gen: Int,
)

/** A bare word that is not a value: `obj`, `endobj`, `stream`, `R`, `n`, `f`, `trailer` and so on. */
internal data class PdfKeyword(val word: String)

/** The file breaks the PDF syntax badly enough that reading stops. */
internal class PdfSyntaxException : RuntimeException()

/** Reads PDF tokens and objects from [buf], starting at [pos] (absolute indices, up to [end]). */
internal class PdfLexer(private val buf: ByteBuffer, var pos: Int, private val end: Int = buf.limit()) {

    fun at(index: Int): Int = if (index in 0 until end) buf.get(index).toInt() and 0xFF else -1

    fun skipSpace() {
        while (pos < end) {
            val c = at(pos)
            when {
                isWhite(c) -> pos++
                c == '%'.code -> while (pos < end && at(pos) != LF && at(pos) != CR) pos++
                else -> return
            }
        }
    }

    /** True if the next word (after spaces) is exactly [word]. Does not move. */
    fun nextWordIs(word: String): Boolean {
        val save = pos
        skipSpace()
        val start = pos
        pos = save
        for (i in word.indices) if (at(start + i) != word[i].code) return false
        return isEndOfWord(at(start + word.length))
    }

    /** Reads one object. Two integers followed by `R` make a reference; other bare words a [PdfKeyword]. */
    fun readObject(depth: Int = 0): Any? {
        if (depth > MAX_NESTING) throw PdfSyntaxException()
        skipSpace()
        val c = at(pos)
        return when {
            c < 0 -> throw PdfSyntaxException()
            c == '/'.code -> readName()
            c == '('.code -> readLiteral()
            c == '<'.code -> if (at(pos + 1) == '<'.code) readDict(depth) else readHex()
            c == '['.code -> readArray(depth)
            c == '+'.code || c == '-'.code || c == '.'.code || isDigit(c) -> readNumberOrRef()
            else -> when (val word = readWord()) {
                "true" -> true
                "false" -> false
                "null" -> null
                // A stray delimiter (`)`, `>`, `]`, `{`, `}`): step over it so reading always moves on.
                "" -> {
                    pos++
                    PdfKeyword(c.toChar().toString())
                }
                else -> PdfKeyword(word)
            }
        }
    }

    fun readWord(): String {
        val start = pos
        while (pos < end && !isEndOfWord(at(pos))) pos++
        return String(ByteArray(pos - start) { buf.get(start + it) }, Charsets.ISO_8859_1)
    }

    private fun readNumberOrRef(): Any {
        val number = readNumber()
        if (number is Long && number >= 0 && number <= Int.MAX_VALUE) {
            val save = pos
            skipSpace()
            if (isDigit(at(pos))) {
                val gen = readNumber()
                if (gen is Long && gen <= Int.MAX_VALUE) {
                    skipSpace()
                    if (at(pos) == 'R'.code && isEndOfWord(at(pos + 1))) {
                        pos++
                        return PdfRef(number.toInt(), gen.toInt())
                    }
                }
            }
            pos = save
        }
        return number
    }

    private fun readNumber(): Any {
        val start = pos
        while (pos < end) {
            val c = at(pos)
            if (isDigit(c) || c == '.'.code || c == '-'.code || c == '+'.code) pos++ else break
        }
        val text = String(ByteArray(pos - start) { buf.get(start + it) }, Charsets.ISO_8859_1)
        // Producers write oddities like "--5" or "5-"; anything unreadable counts as 0, as readers usually do.
        val cleaned = text.trimStart('+')
        if ('.' !in cleaned) cleaned.toLongOrNull()?.let { return it }
        return cleaned.toDoubleOrNull() ?: 0L
    }

    private fun readName(): PdfName {
        pos++
        val out = ByteArrayOutputStream()
        while (pos < end && !isEndOfWord(at(pos))) {
            val c = at(pos)
            if (c == '#'.code && isHex(at(pos + 1)) && isHex(at(pos + 2))) {
                out.write(hexValue(at(pos + 1)) * 16 + hexValue(at(pos + 2)))
                pos += 3
            } else {
                out.write(c)
                pos++
            }
        }
        return PdfName(String(out.toByteArray(), Charsets.ISO_8859_1))
    }

    private fun readLiteral(): PdfString {
        pos++
        val out = ByteArrayOutputStream()
        var depth = 1
        while (pos < end) {
            val c = at(pos++)
            when (c) {
                '\\'.code -> readEscape(out)
                '('.code -> {
                    depth++
                    out.write(c)
                }
                ')'.code -> {
                    depth--
                    if (depth == 0) break
                    out.write(c)
                }
                CR -> {
                    // An end of line inside a string is always read as a single line feed.
                    if (at(pos) == LF) pos++
                    out.write(LF)
                }
                else -> out.write(c)
            }
        }
        return PdfString(out.toByteArray())
    }

    private fun readEscape(out: ByteArrayOutputStream) {
        val c = at(pos++)
        when (c) {
            'n'.code -> out.write(LF)
            'r'.code -> out.write(CR)
            't'.code -> out.write(9)
            'b'.code -> out.write(8)
            'f'.code -> out.write(12)
            CR -> if (at(pos) == LF) pos++ // A backslash at the end of a line joins the lines.
            LF -> Unit
            in '0'.code..'7'.code -> {
                var value = c - '0'.code
                repeat(2) {
                    val next = at(pos)
                    if (next in '0'.code..'7'.code) {
                        value = value * 8 + (next - '0'.code)
                        pos++
                    }
                }
                out.write(value and 0xFF)
            }
            -1 -> Unit
            else -> out.write(c) // \( \) \\ and any other character stand for themselves.
        }
    }

    private fun readHex(): PdfString {
        pos++
        val out = ByteArrayOutputStream()
        var high = -1
        while (pos < end) {
            val c = at(pos++)
            if (c == '>'.code) break
            if (!isHex(c)) continue
            if (high < 0) {
                high = hexValue(c)
            } else {
                out.write(high * 16 + hexValue(c))
                high = -1
            }
        }
        if (high >= 0) out.write(high * 16)
        return PdfString(out.toByteArray())
    }

    private fun readArray(depth: Int): List<Any?> {
        pos++
        val items = ArrayList<Any?>()
        while (true) {
            skipSpace()
            if (pos >= end) break
            if (at(pos) == ']'.code) {
                pos++
                break
            }
            val item = readObject(depth + 1)
            if (item is PdfKeyword && item.word in OBJECT_ENDS) break
            items += item
        }
        return items
    }

    private fun readDict(depth: Int): Map<String, Any?> {
        pos += 2
        val map = LinkedHashMap<String, Any?>()
        while (true) {
            skipSpace()
            if (pos >= end) break
            if (at(pos) == '>'.code && at(pos + 1) == '>'.code) {
                pos += 2
                break
            }
            val key = readObject(depth + 1)
            if (key is PdfKeyword && key.word in OBJECT_ENDS) break
            if (key !is PdfName) continue
            skipSpace()
            if (at(pos) == '>'.code && at(pos + 1) == '>'.code) {
                map[key.name] = null
                continue
            }
            val value = readObject(depth + 1)
            if (value is PdfKeyword && value.word in OBJECT_ENDS) break
            map[key.name] = value
        }
        return map
    }

    companion object {
        const val LF = 10
        const val CR = 13

        /** Arrays and dictionaries nested deeper than this are treated as broken (and can't blow the stack). */
        const val MAX_NESTING = 64

        private val OBJECT_ENDS = setOf("endobj", "stream", "endstream", "obj", "trailer", "xref", "startxref")

        fun isWhite(c: Int): Boolean = c == 0 || c == 9 || c == LF || c == 12 || c == CR || c == 32

        fun isDigit(c: Int): Boolean = c in '0'.code..'9'.code

        fun isDelimiter(c: Int): Boolean = when (c) {
            '('.code, ')'.code, '<'.code, '>'.code, '['.code, ']'.code, '{'.code, '}'.code, '/'.code, '%'.code -> true
            else -> false
        }

        fun isEndOfWord(c: Int): Boolean = c < 0 || isWhite(c) || isDelimiter(c)

        private fun isHex(c: Int): Boolean =
            isDigit(c) || c in 'a'.code..'f'.code || c in 'A'.code..'F'.code

        private fun hexValue(c: Int): Int = when (c) {
            in '0'.code..'9'.code -> c - '0'.code
            in 'a'.code..'f'.code -> c - 'a'.code + 10
            else -> c - 'A'.code + 10
        }
    }
}
