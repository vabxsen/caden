package com.vabxsen.caden.data.files.pdf

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.zip.DataFormatException
import java.util.zip.Inflater
import kotlin.math.abs

/**
 * Random access to a PDF's objects, read straight from [buf] (usually a memory-mapped file) and only as far as
 * they are asked for. Handles cross-reference tables and streams (PDF 1.5), incremental updates, object
 * streams, Flate with PNG predictors and the standard security handler. A file whose cross-reference table is
 * broken is scanned for its objects instead, as other readers do.
 *
 * Not thread-safe; every limit below keeps a hostile file from running away with time or memory.
 */
internal class PdfFile private constructor(private val buf: ByteBuffer) {

    private val size = buf.limit()

    private sealed interface Entry
    private data class InFile(val offset: Long) : Entry
    private data class InStream(val stream: Int, val index: Int) : Entry
    private data object Free : Entry

    private val entries = HashMap<Int, Entry>()
    private val trailerMap = HashMap<String, Any?>()
    private val objects = HashMap<Int, Any?>()
    private val objectStreams = object : LinkedHashMap<Int, ObjectStream>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, ObjectStream>?): Boolean = size > 8
    }
    private var crypt: PdfCrypt? = null
    private var encryptNum = -1
    private var loadsLeft = MAX_OBJECT_LOADS
    private var decodedLeft = MAX_DECODED_TOTAL

    /** Offsets found by scanning the file, once the cross-reference table has let us down. */
    private var scanned: HashMap<Int, Entry>? = null

    val trailer: Map<String, Any?> get() = trailerMap

    private class ObjectStream(val data: ByteArray, val first: Int, val members: List<Pair<Int, Int>>)

    /** Object [num], or null if it doesn't exist or can't be read. */
    fun get(num: Int): Any? {
        if (objects.containsKey(num)) return objects[num]
        if (--loadsLeft < 0) throw PdfSyntaxException()
        // Marked first, so an object that (through a broken /Length, say) refers to itself reads as null.
        objects[num] = null
        val value = load(num)
        objects[num] = value
        return value
    }

    /** [value] with references followed (a few hops at most). */
    fun resolve(value: Any?): Any? {
        var current = value
        var hops = 0
        while (current is PdfRef && hops++ < MAX_REF_HOPS) current = get(current.num)
        return if (current is PdfRef) null else current
    }

    @Suppress("UNCHECKED_CAST")
    fun dict(value: Any?): Map<String, Any?>? = when (val resolved = resolve(value)) {
        is Map<*, *> -> resolved as Map<String, Any?>
        is PdfStream -> resolved.dict
        else -> null
    }

    fun array(value: Any?): List<Any?>? = resolve(value) as? List<Any?>

    fun name(value: Any?): String? = (resolve(value) as? PdfName)?.name

    private fun load(num: Int): Any? {
        readEntry(entries[num], num)?.let { return it }
        // Not where the table says (or not in it): look where the objects really are.
        scanned?.let { return readEntry(it[num], num) }
        if (entries[num] == Free) return null
        scan()
        return readEntry(scanned?.get(num), num)
    }

    private fun readEntry(entry: Entry?, num: Int): Any? = when (entry) {
        is InFile -> readIndirect(entry.offset, num)?.let { (gen, value) -> decrypted(value, num, gen) }
        is InStream -> fromObjectStream(entry.stream, entry.index, num)
        else -> null
    }

    /** The object at [offset] (`num gen obj ... endobj`), with its generation; null if it isn't object [expected]. */
    private fun readIndirect(offset: Long, expected: Int?): Pair<Int, Any?>? {
        if (offset !in 0 until size) return null
        val lexer = PdfLexer(buf, offset.toInt())
        val num = lexer.readObject() as? Long ?: return null
        val gen = lexer.readObject() as? Long ?: return null
        if ((lexer.readObject() as? PdfKeyword)?.word != "obj") return null
        if (expected != null && num.toInt() != expected) return null
        val value = lexer.readObject()
        if (value is Map<*, *> && lexer.nextWordIs("stream")) {
            lexer.skipSpace()
            lexer.pos += STREAM.size
            // The data starts after the end of line (CRLF or LF; some writers use a bare CR).
            if (lexer.at(lexer.pos) == PdfLexer.CR) lexer.pos++
            if (lexer.at(lexer.pos) == PdfLexer.LF) lexer.pos++
            val start = lexer.pos
            @Suppress("UNCHECKED_CAST")
            val dict = value as Map<String, Any?>
            var length = (resolve(dict["Length"]) as? Number)?.toLong() ?: -1L
            if (length < 0 || start + length > size || !endstreamAt((start + length).toInt())) {
                length = findEndstream(start).toLong()
            }
            return gen.toInt() to PdfStream(dict, start, length.toInt(), num.toInt(), gen.toInt())
        }
        return gen.toInt() to value
    }

    private fun endstreamAt(position: Int): Boolean {
        val lexer = PdfLexer(buf, position)
        return lexer.nextWordIs("endstream")
    }

    /** Where a stream's data ends when its /Length is wrong: just before `endstream` and its end of line. */
    private fun findEndstream(start: Int): Int {
        var end = indexOf(ENDSTREAM, start, size).let { if (it < 0) size else it }
        if (end > start && byteAt(end - 1) == PdfLexer.LF) end--
        if (end > start && byteAt(end - 1) == PdfLexer.CR) end--
        return end - start
    }

    private fun fromObjectStream(streamNum: Int, index: Int, num: Int): Any? {
        val stream = objectStream(streamNum) ?: return null
        val offset = stream.members.getOrNull(index)?.takeIf { it.first == num }?.second
            ?: stream.members.firstOrNull { it.first == num }?.second
            ?: return null
        // Strings inside an object stream were decrypted with the stream itself.
        return PdfLexer(ByteBuffer.wrap(stream.data), stream.first + offset).readObject()
    }

    private fun objectStream(num: Int): ObjectStream? {
        objectStreams[num]?.let { return it }
        val stream = get(num) as? PdfStream ?: return null
        val data = decode(stream) ?: return null
        val count = (stream.dict["N"] as? Long)?.toInt() ?: return null
        val first = (stream.dict["First"] as? Long)?.toInt() ?: return null
        if (count !in 0..MAX_OBJECT_STREAM_MEMBERS || first !in 0..data.size) return null
        val lexer = PdfLexer(ByteBuffer.wrap(data), 0, first)
        val members = ArrayList<Pair<Int, Int>>(count)
        repeat(count) {
            val member = lexer.readObject() as? Long ?: return@repeat
            val offset = lexer.readObject() as? Long ?: return@repeat
            members += member.toInt() to offset.toInt()
        }
        return ObjectStream(data, first, members).also { objectStreams[num] = it }
    }

    /** [value] (read from object [num]) with its strings decrypted. */
    private fun decrypted(value: Any?, num: Int, gen: Int): Any? {
        val crypt = crypt ?: return value
        if (num == encryptNum) return value
        fun walk(item: Any?, depth: Int): Any? = when {
            depth > PdfLexer.MAX_NESTING -> item
            item is PdfString -> PdfString(crypt.decryptString(item.bytes, num, gen))
            item is List<*> -> item.map { walk(it, depth + 1) }
            item is Map<*, *> -> item.entries.associate { (key, v) -> key as String to walk(v, depth + 1) }
            item is PdfStream -> PdfStream(
                @Suppress("UNCHECKED_CAST") (walk(item.dict, depth + 1) as Map<String, Any?>),
                item.start,
                item.length,
                item.num,
                item.gen,
            )
            else -> item
        }
        return walk(value, 0)
    }

    /** A stream's data with its filters undone, or null for a filter Caden doesn't read. */
    fun decode(stream: PdfStream): ByteArray? {
        if (stream.length <= 0 || stream.start >= size) return ByteArray(0)
        val length = minOf(stream.length, size - stream.start)
        var data = ByteArray(length)
        buf.duplicate().apply { position(stream.start) }.get(data)
        val crypt = crypt
        if (crypt != null && stream.num != encryptNum && name(stream.dict["Type"]) != "XRef") {
            data = crypt.decryptStream(data, stream.num, stream.gen)
        }
        val filters = when (val filter = resolve(stream.dict["Filter"])) {
            null -> emptyList()
            is PdfName -> listOf(filter.name)
            is List<*> -> filter.map { (resolve(it) as? PdfName)?.name ?: return null }
            else -> return null
        }
        val parameters = resolve(stream.dict["DecodeParms"] ?: stream.dict["DP"])
        for ((i, filter) in filters.withIndex()) {
            val params = dict(if (parameters is List<*>) parameters.getOrNull(i) else parameters)
            data = when (filter) {
                "FlateDecode", "Fl" -> unpredict(inflate(data), params)
                "ASCIIHexDecode", "AHx" -> PdfLexer(ByteBuffer.wrap(byteArrayOf('<'.code.toByte()) + data), 0).readObject()
                    .let { (it as? PdfString)?.bytes ?: return null }
                else -> return null
            }
        }
        return data
    }

    private fun inflate(input: ByteArray): ByteArray {
        // Some writers leave out the zlib header, so raw deflate is tried when the first try reads nothing.
        return inflate(input, nowrap = false) ?: inflate(input, nowrap = true) ?: ByteArray(0)
    }

    private fun inflate(input: ByteArray, nowrap: Boolean): ByteArray? {
        val inflater = Inflater(nowrap)
        try {
            inflater.setInput(input)
            val out = ByteArrayOutputStream(maxOf(64, input.size * 3))
            val chunk = ByteArray(16 * 1024)
            while (!inflater.finished()) {
                val count = try {
                    inflater.inflate(chunk)
                } catch (_: DataFormatException) {
                    // Keep what came out before the damage, as other readers do.
                    return if (out.size() > 0) out.toByteArray() else null
                }
                if (count == 0 && (inflater.needsInput() || inflater.needsDictionary())) break
                out.write(chunk, 0, count)
                decodedLeft -= count
                if (decodedLeft < 0 || out.size() > MAX_DECODED_STREAM) throw PdfSyntaxException()
            }
            return if (out.size() == 0 && !inflater.finished()) null else out.toByteArray()
        } finally {
            inflater.end()
        }
    }

    /** Undoes a PNG predictor (/Predictor 10 to 15), the kind cross-reference streams use. */
    private fun unpredict(data: ByteArray, params: Map<String, Any?>?): ByteArray {
        if (params == null) return data
        val predictor = (params["Predictor"] as? Long)?.toInt() ?: 1
        if (predictor < 10) return data
        val colors = ((params["Colors"] as? Long)?.toInt() ?: 1).coerceIn(1, 32)
        val bits = ((params["BitsPerComponent"] as? Long)?.toInt() ?: 8).coerceIn(1, 16)
        val columns = ((params["Columns"] as? Long)?.toInt() ?: 1).coerceIn(1, 1 shl 20)
        val pixelBytes = maxOf(1, (colors * bits + 7) / 8)
        val rowBytes = (colors * bits * columns + 7) / 8
        val rows = data.size / (rowBytes + 1)
        val out = ByteArray(rows * rowBytes)
        for (row in 0 until rows) {
            val type = data[row * (rowBytes + 1)].toInt() and 0xFF
            val src = row * (rowBytes + 1) + 1
            val dst = row * rowBytes
            for (i in 0 until rowBytes) {
                val raw = data[src + i].toInt() and 0xFF
                val left = if (i >= pixelBytes) out[dst + i - pixelBytes].toInt() and 0xFF else 0
                val up = if (row > 0) out[dst - rowBytes + i].toInt() and 0xFF else 0
                val upLeft = if (row > 0 && i >= pixelBytes) out[dst - rowBytes + i - pixelBytes].toInt() and 0xFF else 0
                val value = when (type) {
                    1 -> raw + left
                    2 -> raw + up
                    3 -> raw + (left + up) / 2
                    4 -> raw + paeth(left, up, upLeft)
                    else -> raw
                }
                out[dst + i] = value.toByte()
            }
        }
        return out
    }

    private fun paeth(a: Int, b: Int, c: Int): Int {
        val p = a + b - c
        val pa = abs(p - a)
        val pb = abs(p - b)
        val pc = abs(p - c)
        return if (pa <= pb && pa <= pc) a else if (pb <= pc) b else c
    }

    // ---- Cross-reference ----

    /** Reads every cross-reference section from the last one back. False if not even the last one reads. */
    private fun readCrossReference(): Boolean {
        var offset: Long? = findStartXref() ?: return false
        val visited = HashSet<Long>()
        var sections = 0
        while (offset != null && visited.add(offset) && sections < MAX_SECTIONS) {
            val trailer = try {
                readSection(offset)
            } catch (_: PdfSyntaxException) {
                null
            } ?: return sections > 0
            // Newest first: a key the newer trailer has wins.
            for ((key, value) in trailer) if (!trailerMap.containsKey(key)) trailerMap[key] = value
            offset = (trailer["Prev"] as? Number)?.toLong()
            sections++
        }
        return true
    }

    private fun findStartXref(): Long? {
        val from = maxOf(0, size - STARTXREF_SEARCH)
        val at = lastIndexOf(STARTXREF, from, size)
        if (at < 0) return null
        return PdfLexer(buf, at + STARTXREF.size).readObject() as? Long
    }

    /** One section, a table or a stream; returns its trailer dictionary. */
    private fun readSection(offset: Long): Map<String, Any?>? {
        if (offset !in 0 until size) return null
        val lexer = PdfLexer(buf, offset.toInt())
        if (lexer.nextWordIs("xref")) {
            lexer.skipSpace()
            lexer.pos += 4
            val trailer = readTable(lexer) ?: return null
            // A "hybrid" file keeps its compressed objects in a stream next to the table.
            (trailer["XRefStm"] as? Number)?.toLong()?.let { stmOffset ->
                (readIndirect(stmOffset, null)?.second as? PdfStream)?.let { readXrefStream(it) }
            }
            return trailer
        }
        val stream = readIndirect(offset, null)?.second as? PdfStream ?: return null
        if (name(stream.dict["Type"]) != "XRef") return null
        readXrefStream(stream)
        return stream.dict
    }

    @Suppress("UNCHECKED_CAST")
    private fun readTable(lexer: PdfLexer): Map<String, Any?>? {
        while (!lexer.nextWordIs("trailer")) {
            var first = lexer.readObject() as? Long ?: return null
            val count = lexer.readObject() as? Long ?: return null
            if (count !in 0..MAX_TABLE_ENTRIES) return null
            for (i in 0 until count) {
                val offset = lexer.readObject() as? Long ?: return null
                val gen = lexer.readObject() as? Long ?: return null
                val type = (lexer.readObject() as? PdfKeyword)?.word ?: return null
                // A common mistake: a table numbered from 1 whose first entry is really object 0's.
                if (i == 0L && first == 1L && type == "f" && offset == 0L && gen == 65535L) first = 0
                val num = (first + i).toInt()
                if (type == "n" && offset > 0) entries.putIfAbsent(num, InFile(offset)) else entries.putIfAbsent(num, Free)
            }
        }
        lexer.skipSpace()
        lexer.pos += "trailer".length
        return lexer.readObject() as? Map<String, Any?>
    }

    private fun readXrefStream(stream: PdfStream) {
        val widths = (stream.dict["W"] as? List<*>)?.map { (it as? Long)?.toInt() ?: -1 } ?: return
        if (widths.size < 3 || widths.any { it !in 0..8 }) return
        val total = (stream.dict["Size"] as? Long) ?: 0L
        val index = (stream.dict["Index"] as? List<*>)?.map { it as? Long ?: 0L } ?: listOf(0L, total)
        val data = decode(stream) ?: return
        val rowBytes = widths.sum()
        if (rowBytes == 0) return
        var position = 0
        for (k in 0 until index.size / 2) {
            val first = index[2 * k]
            val count = index[2 * k + 1]
            if (count !in 0..MAX_TABLE_ENTRIES) return
            for (i in 0 until count) {
                if (position + rowBytes > data.size) return
                val type = if (widths[0] == 0) 1L else field(data, position, widths[0])
                val second = field(data, position + widths[0], widths[1])
                val third = field(data, position + widths[0] + widths[1], widths[2])
                position += rowBytes
                val num = (first + i).toInt()
                when (type) {
                    1L -> entries.putIfAbsent(num, InFile(second))
                    2L -> entries.putIfAbsent(num, InStream(second.toInt(), third.toInt()))
                    else -> entries.putIfAbsent(num, Free)
                }
            }
        }
    }

    private fun field(data: ByteArray, at: Int, width: Int): Long {
        var value = 0L
        for (i in 0 until width) value = (value shl 8) or (data[at + i].toLong() and 0xFF)
        return value
    }

    /**
     * Finds every `num gen obj` in the file (the last copy of an object wins, as in an incremental update), the
     * members of object streams, and the trailer, for files whose cross-reference table is missing or wrong.
     */
    private fun scan() {
        if (scanned != null) return
        val found = HashMap<Int, Entry>()
        scanned = found
        val streams = ArrayList<Int>()
        val trailers = ArrayList<Map<String, Any?>>()
        var catalog = -1
        var at = 0
        while (true) {
            at = indexOf(OBJ, at, size)
            if (at < 0) break
            val keyword = at
            at += OBJ.size
            if (!PdfLexer.isEndOfWord(byteAt(at)) || keyword == 0 || !PdfLexer.isWhite(byteAt(keyword - 1))) continue
            val numStart = objectNumberStart(keyword) ?: continue
            val num = readDigits(numStart) ?: continue
            found[num] = InFile(numStart.toLong())
            val head = String(ByteArray(minOf(HEAD_PEEK, size - at)) { buf.get(at + it) }, Charsets.ISO_8859_1)
            when {
                "/ObjStm" in head -> streams += num
                "/XRef" in head -> (readIndirect(numStart.toLong(), num)?.second as? PdfStream)?.let { trailers += it.dict }
                "/Catalog" in head -> catalog = num
            }
        }
        var t = 0
        while (true) {
            t = indexOf(TRAILER, t, size)
            if (t < 0) break
            t += TRAILER.size
            @Suppress("UNCHECKED_CAST")
            (runCatching { PdfLexer(buf, t).readObject() }.getOrNull() as? Map<String, Any?>)?.let { trailers += it }
        }
        // Later trailers belong to later updates.
        if (trailerMap["Root"] == null) {
            val latest = trailers.lastOrNull { it["Root"] != null }
            if (latest != null) {
                trailerMap.putAll(latest)
            } else if (catalog >= 0) {
                trailerMap["Root"] = PdfRef(catalog, 0)
            }
        }
        objects.clear()
        for (streamNum in streams) {
            val stream = runCatching { objectStream(streamNum) }.getOrNull() ?: continue
            stream.members.forEachIndexed { index, (member, _) -> found.putIfAbsent(member, InStream(streamNum, index)) }
        }
    }

    /** Where `num gen` starts, reading back from the `obj` at [keyword]; null if the words before aren't that. */
    private fun objectNumberStart(keyword: Int): Int? {
        var p = keyword - 1
        while (p >= 0 && PdfLexer.isWhite(byteAt(p))) p--
        val genEnd = p + 1
        while (p >= 0 && PdfLexer.isDigit(byteAt(p))) p--
        if (p + 1 == genEnd) return null
        val genStart = p + 1
        while (p >= 0 && PdfLexer.isWhite(byteAt(p))) p--
        if (p + 1 == genStart) return null
        val numEnd = p + 1
        while (p >= 0 && PdfLexer.isDigit(byteAt(p))) p--
        val numStart = p + 1
        if (numStart == numEnd || numEnd - numStart > 10) return null
        if (numStart > 0 && !PdfLexer.isEndOfWord(byteAt(numStart - 1))) return null
        return numStart
    }

    private fun readDigits(at: Int): Int? {
        var value = 0L
        var p = at
        while (PdfLexer.isDigit(byteAt(p))) {
            value = value * 10 + (byteAt(p) - '0'.code)
            p++
        }
        return value.takeIf { it <= Int.MAX_VALUE }?.toInt()
    }

    private fun setUpEncryption(password: String?): Boolean {
        val encrypt = trailerMap["Encrypt"] ?: return true
        encryptNum = (encrypt as? PdfRef)?.num ?: -1
        val dict = dict(encrypt) ?: return false
        val id = (resolve(array(trailerMap["ID"])?.firstOrNull()) as? PdfString)?.bytes ?: ByteArray(0)
        crypt = PdfCrypt.open({ key -> resolve(dict[key]) }, id, password) ?: return false
        // Anything read before now (the /Encrypt dictionary aside) still has encrypted strings.
        objects.keys.retainAll { it == encryptNum }
        objectStreams.clear()
        return true
    }

    private fun byteAt(index: Int): Int = if (index in 0 until size) buf.get(index).toInt() and 0xFF else -1

    private fun indexOf(pattern: ByteArray, from: Int, to: Int): Int {
        val last = to - pattern.size
        var i = maxOf(from, 0)
        while (i <= last) {
            var match = true
            for (j in pattern.indices) {
                if (buf.get(i + j) != pattern[j]) {
                    match = false
                    break
                }
            }
            if (match) return i
            i++
        }
        return -1
    }

    private fun lastIndexOf(pattern: ByteArray, from: Int, to: Int): Int {
        var i = to - pattern.size
        while (i >= from) {
            var match = true
            for (j in pattern.indices) {
                if (buf.get(i + j) != pattern[j]) {
                    match = false
                    break
                }
            }
            if (match) return i
            i--
        }
        return -1
    }

    companion object {
        private val STARTXREF = "startxref".toByteArray(Charsets.ISO_8859_1)
        private val STREAM = "stream".toByteArray(Charsets.ISO_8859_1)
        private val ENDSTREAM = "endstream".toByteArray(Charsets.ISO_8859_1)
        private val OBJ = "obj".toByteArray(Charsets.ISO_8859_1)
        private val TRAILER = "trailer".toByteArray(Charsets.ISO_8859_1)

        private const val STARTXREF_SEARCH = 4096
        private const val HEAD_PEEK = 160
        private const val MAX_SECTIONS = 256
        private const val MAX_TABLE_ENTRIES = 10_000_000L
        private const val MAX_OBJECT_STREAM_MEMBERS = 1_000_000
        private const val MAX_REF_HOPS = 32
        private const val MAX_OBJECT_LOADS = 200_000
        private const val MAX_DECODED_STREAM = 64 * 1024 * 1024
        private const val MAX_DECODED_TOTAL = 256L * 1024 * 1024

        /**
         * Opens [buf] as a PDF; [password] as typed (null: none, or the empty password). Null if the file isn't
         * a PDF Caden can read or the password doesn't open it.
         */
        fun open(buf: ByteBuffer, password: String?): PdfFile? {
            val file = PdfFile(buf.duplicate())
            if (!file.readCrossReference() || file.trailerMap["Root"] == null) file.scan()
            if (file.trailerMap["Root"] == null) return null
            if (!file.setUpEncryption(password)) return null
            return file
        }
    }
}
