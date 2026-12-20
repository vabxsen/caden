package com.vabxsen.caden.data.files

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.SequenceInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream
import kotlin.math.max
import kotlin.math.min

/**
 * Reads single entries of a zip file held in a [ByteBuffer] (usually a mapped file) through its central
 * directory, so one entry is read without inflating everything stored before it. Stored and deflated entries
 * only; zip64 and encrypted archives read as unusable. Not thread-safe to build, safe to read from afterwards
 * (each read works on its own view of the buffer).
 */
class ZipArchive private constructor(private val buffer: ByteBuffer, private val entries: Map<String, Entry>) {

    /** One file in the archive, as its central directory describes it. */
    class Entry internal constructor(
        val name: String,
        val size: Long,
        internal val compressedSize: Long,
        internal val method: Int,
        internal val localHeaderOffset: Long,
        internal val encrypted: Boolean,
    )

    val names: Set<String> get() = entries.keys

    /** The entry called [name], or failing that one whose name differs only in case. */
    fun find(name: String): Entry? =
        entries[name] ?: entries.values.firstOrNull { it.name.equals(name, ignoreCase = true) }

    /** Reads [name] whole, or null if it's missing, larger than [maxBytes] or unreadable. */
    fun read(name: String, maxBytes: Int): ByteArray? {
        val entry = find(name) ?: return null
        if (entry.encrypted || entry.size > maxBytes) return null
        return try {
            open(entry)?.use { it.readAtMost(maxBytes) }
        } catch (_: IOException) {
            null
        }
    }

    /** [entry]'s data, or null if it uses another method or its local header is broken. */
    private fun open(entry: Entry): InputStream? {
        val view = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val local = entry.localHeaderOffset
        if (local + LOCAL_HEADER > view.limit()) return null
        val at = local.toInt()
        if (view.getInt(at) != LOCAL_SIGNATURE) return null
        val start = local + LOCAL_HEADER + view.u16(at + LOCAL_NAME_LENGTH) + view.u16(at + LOCAL_EXTRA_LENGTH)
        val end = start + entry.compressedSize
        if (end > view.limit()) return null
        view.limit(end.toInt())
        view.position(start.toInt())
        val raw = ByteBufferInputStream(view.slice())
        return when (entry.method) {
            STORED -> raw
            DEFLATED -> RawInflaterStream(raw)
            else -> null
        }
    }

    companion object {
        /**
         * Reads the central directory of the zip in [buffer]; null if it isn't a zip this can read. Keeps at most
         * [maxEntries] entries.
         */
        fun read(buffer: ByteBuffer, maxEntries: Int = MAX_ENTRIES): ZipArchive? {
            val view = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
            val size = view.limit()
            if (size < END_RECORD) return null
            val end = findEndRecord(view, size)
            if (end < 0) return null
            val count = view.u16(end + END_COUNT)
            val directorySize = view.u32(end + END_DIRECTORY_SIZE)
            val directoryOffset = view.u32(end + END_DIRECTORY_OFFSET)
            // Zip64 marks these as all ones; such archives are past what a book or a preview needs.
            if (count == U16_MAX || directoryOffset == U32_MAX) return null
            if (directoryOffset + directorySize > end) return null

            val entries = LinkedHashMap<String, Entry>()
            var at = directoryOffset.toInt()
            repeat(min(count, maxEntries)) {
                if (at + CENTRAL_HEADER > end || view.getInt(at) != CENTRAL_SIGNATURE) return@repeat
                val nameLength = view.u16(at + CENTRAL_NAME_LENGTH)
                if (at + CENTRAL_HEADER + nameLength > end) return@repeat
                val nameBytes = ByteArray(nameLength)
                view.position(at + CENTRAL_HEADER)
                view.get(nameBytes)
                val name = String(nameBytes, Charsets.UTF_8)
                entries.putIfAbsent(
                    name,
                    Entry(
                        name = name,
                        size = view.u32(at + CENTRAL_SIZE),
                        compressedSize = view.u32(at + CENTRAL_COMPRESSED_SIZE),
                        method = view.u16(at + CENTRAL_METHOD),
                        localHeaderOffset = view.u32(at + CENTRAL_LOCAL_OFFSET),
                        encrypted = view.u16(at + CENTRAL_FLAGS) and FLAG_ENCRYPTED != 0,
                    ),
                )
                at += CENTRAL_HEADER + nameLength + view.u16(at + CENTRAL_EXTRA_LENGTH) +
                    view.u16(at + CENTRAL_COMMENT_LENGTH)
            }
            return ZipArchive(buffer, entries)
        }

        /** The end-of-central-directory record: within the last 64 kB (its comment's most) of the file. */
        private fun findEndRecord(view: ByteBuffer, size: Int): Int {
            val lowest = max(0, size - END_RECORD - U16_MAX)
            var at = size - END_RECORD
            while (at >= lowest) {
                if (view.getInt(at) == END_SIGNATURE) return at
                at--
            }
            return -1
        }

        private fun ByteBuffer.u16(at: Int): Int = getShort(at).toInt() and 0xFFFF
        private fun ByteBuffer.u32(at: Int): Long = getInt(at).toLong() and 0xFFFFFFFFL

        private const val LOCAL_SIGNATURE = 0x04034b50
        private const val CENTRAL_SIGNATURE = 0x02014b50
        private const val END_SIGNATURE = 0x06054b50

        private const val LOCAL_HEADER = 30
        private const val LOCAL_NAME_LENGTH = 26
        private const val LOCAL_EXTRA_LENGTH = 28

        private const val CENTRAL_HEADER = 46
        private const val CENTRAL_FLAGS = 8
        private const val CENTRAL_METHOD = 10
        private const val CENTRAL_COMPRESSED_SIZE = 20
        private const val CENTRAL_SIZE = 24
        private const val CENTRAL_NAME_LENGTH = 28
        private const val CENTRAL_EXTRA_LENGTH = 30
        private const val CENTRAL_COMMENT_LENGTH = 32
        private const val CENTRAL_LOCAL_OFFSET = 42

        private const val END_RECORD = 22
        private const val END_COUNT = 10
        private const val END_DIRECTORY_SIZE = 12
        private const val END_DIRECTORY_OFFSET = 16

        private const val FLAG_ENCRYPTED = 1
        private const val STORED = 0
        private const val DEFLATED = 8
        private const val U16_MAX = 0xFFFF
        private const val U32_MAX = 0xFFFFFFFFL
        private const val MAX_ENTRIES = 20_000
    }
}

/** Reads all of this stream; null if it holds more than [maxBytes]. */
internal fun InputStream.readAtMost(maxBytes: Int): ByteArray? {
    val output = ByteArrayOutputStream(min(maxBytes, READ_CHUNK))
    val chunk = ByteArray(READ_CHUNK)
    while (true) {
        val n = read(chunk)
        if (n < 0) return output.toByteArray()
        if (output.size() + n > maxBytes) return null
        output.write(chunk, 0, n)
    }
}

private const val READ_CHUNK = 64 * 1024

private class ByteBufferInputStream(private val buffer: ByteBuffer) : InputStream() {
    override fun read(): Int = if (buffer.hasRemaining()) buffer.get().toInt() and 0xFF else -1

    override fun read(target: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (!buffer.hasRemaining()) return -1
        val n = min(length, buffer.remaining())
        buffer.get(target, offset, n)
        return n
    }

    override fun available(): Int = buffer.remaining()
}

/**
 * Raw deflate (as zip stores it). zlib wants one extra byte after raw data, so a zero follows the entry. The
 * inflater is Caden's own, so it is ended here: InflaterInputStream only ends inflaters it made itself.
 */
private class RawInflaterStream(input: InputStream) : InflaterInputStream(
    SequenceInputStream(input, ByteArrayInputStream(ByteArray(1))),
    Inflater(true),
    READ_CHUNK,
) {
    override fun close() {
        try {
            super.close()
        } finally {
            inf.end()
        }
    }
}
