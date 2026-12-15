package com.vabxsen.caden.data.files

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.BitSet

/**
 * A read-only view of a Compound File Binary container ([MS-CFB]), the format of old Office files (.doc,
 * .xls, .ppt) and of password-protected new ones. Only what Caden needs: the names of the streams at the top
 * level, and their bytes.
 *
 * Reads from a [ByteBuffer], so a large file can be memory-mapped rather than loaded: only the streams asked
 * for are copied out. Never trusts the file: every sector number, chain and size is checked, so a damaged or
 * hostile file gives null, never an exception or an endless loop. Pure Kotlin, unit-tested on the JVM.
 */
class Cfb private constructor(
    private val data: ByteBuffer,
    private val sectorSize: Int,
    private val fat: IntArray,
    private val miniFat: IntArray,
    private val miniStream: ByteBuffer?,
    private val miniCutoff: Long,
    private val streams: Map<String, Entry>,
) {
    private class Entry(val start: Int, val size: Long)

    /** Names of the streams directly inside the root storage, such as "WordDocument" or "Workbook". */
    val streamNames: Set<String> get() = streams.keys

    /** The bytes of the top-level stream [name], or null if there is none or it can't be read. */
    fun stream(name: String): ByteArray? {
        val entry = streams[name] ?: return null
        // An empty stream has no sectors at all, so there may be no mini stream to read it from.
        if (entry.size == 0L) return ByteArray(0)
        return try {
            if (entry.size < miniCutoff) {
                val mini = miniStream ?: return null
                readChain(mini, entry.start, MINI_SECTOR_SIZE, miniFat, entry.size, sectorOffset = 0)
            } else {
                readChain(data, entry.start, sectorSize, fat, entry.size, sectorOffset = 1)
            }
        } catch (_: IndexOutOfBoundsException) {
            null
        }
    }

    companion object {
        private val MAGIC = byteArrayOf(
            0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0xA1.toByte(), 0xB1.toByte(), 0x1A, 0xE1.toByte(),
        )

        /** A FAT entry: the last sector of a chain. Larger values mark free, FAT and DIFAT sectors. */
        private const val END_OF_CHAIN = -2

        /** The largest real sector number (0xFFFFFFFA), seen as an unsigned 32-bit value. */
        private const val MAX_REGULAR_SECTOR = 0xFFFFFFFAL

        private const val HEADER_SIZE = 512
        private const val HEADER_DIFAT_ENTRIES = 109
        private const val DIRECTORY_ENTRY_SIZE = 128
        private const val MINI_SECTOR_SIZE = 64
        private const val MAX_NAME_BYTES = 64

        private const val TYPE_STREAM = 2
        private const val TYPE_ROOT = 5

        /** A sibling or child pointer that points nowhere. */
        private const val NO_STREAM = -1

        /** True if [bytes] start with the CFB signature. */
        fun isCfb(bytes: ByteArray, length: Int = bytes.size): Boolean =
            length >= MAGIC.size && MAGIC.indices.all { bytes[it] == MAGIC[it] }

        /**
         * Parses the first [length] bytes of [bytes]. Returns null if they are not a CFB file or are damaged
         * (including cut short: a stream that runs past [length] reads as null).
         */
        fun parse(bytes: ByteArray, length: Int = bytes.size): Cfb? =
            parse(ByteBuffer.wrap(bytes, 0, minOf(length, bytes.size)).slice())

        /** Parses [buffer] from its position to its limit (a memory-mapped file, say). */
        fun parse(buffer: ByteBuffer): Cfb? {
            val data = buffer.slice().order(ByteOrder.LITTLE_ENDIAN)
            if (data.limit() < HEADER_SIZE) return null
            if (MAGIC.indices.any { data.get(it) != MAGIC[it] }) return null
            return try {
                parseHeader(data)
            } catch (_: IndexOutOfBoundsException) {
                // Every read is bounds-checked; this is only a backstop.
                null
            }
        }

        private fun parseHeader(data: ByteBuffer): Cfb? {
            val length = data.limit()
            val sectorShift = u16(data, 0x1E)
            val miniShift = u16(data, 0x20)
            if (sectorShift != 9 && sectorShift != 12) return null
            if (miniShift != 6) return null
            val sectorSize = 1 shl sectorShift
            // Sectors after the header, counting a short last one.
            val sectorCount = (length - 1) / sectorSize
            val fatSectorCount = data.getInt(0x2C)
            val firstDirectorySector = data.getInt(0x30)
            val miniCutoff = data.getInt(0x38).toLong() and 0xFFFFFFFFL
            val firstMiniFatSector = data.getInt(0x3C)
            var difatSector = data.getInt(0x44)
            val difatSectorCount = data.getInt(0x48)
            if (fatSectorCount < 0 || fatSectorCount > sectorCount) return null
            if (difatSectorCount < 0 || difatSectorCount > sectorCount) return null

            // Where the FAT itself lives: 109 entries in the header, the rest in a chain of DIFAT sectors.
            val fatSectors = ArrayList<Int>(fatSectorCount)
            for (i in 0 until minOf(HEADER_DIFAT_ENTRIES, fatSectorCount)) fatSectors += data.getInt(0x4C + i * 4)
            val perDifat = sectorSize / 4 - 1
            var difatRead = 0
            while (fatSectors.size < fatSectorCount) {
                if (difatSector !in 0 until sectorCount || difatRead++ >= difatSectorCount) return null
                val offset = sectorStart(difatSector, sectorSize)
                if (offset + sectorSize > length) return null
                for (i in 0 until perDifat) {
                    if (fatSectors.size >= fatSectorCount) break
                    fatSectors += data.getInt(offset + i * 4)
                }
                difatSector = data.getInt(offset + perDifat * 4)
            }

            val perSector = sectorSize / 4
            val fat = IntArray(fatSectors.size * perSector)
            fatSectors.forEachIndexed { index, sector ->
                if (sector !in 0 until sectorCount) return null
                val offset = sectorStart(sector, sectorSize)
                if (offset + sectorSize > length) return null
                for (i in 0 until perSector) fat[index * perSector + i] = data.getInt(offset + i * 4)
            }

            val directory = readChain(data, firstDirectorySector, sectorSize, fat, size = null, sectorOffset = 1)
                ?: return null
            val entryCount = directory.size / DIRECTORY_ENTRY_SIZE
            if (entryCount == 0) return null
            if (directory[0x42].toInt() != TYPE_ROOT) return null

            val miniFatBytes = if (isRegular(firstMiniFatSector)) {
                readChain(data, firstMiniFatSector, sectorSize, fat, size = null, sectorOffset = 1)
            } else {
                null
            }
            val miniFat = miniFatBytes?.let { bytes -> IntArray(bytes.size / 4) { i32(bytes, it * 4) } } ?: IntArray(0)
            val rootStart = i32(directory, 0x74)
            val rootSize = u32(directory, 0x78)
            val miniStream = if (rootSize > 0 && isRegular(rootStart)) {
                readChain(data, rootStart, sectorSize, fat, rootSize, sectorOffset = 1)
                    ?.let { ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN) }
            } else {
                null
            }

            // The root's children form a tree through their sibling pointers; walk it without recursion.
            val streams = HashMap<String, Entry>()
            val seen = BooleanArray(entryCount)
            val pending = ArrayDeque<Int>()
            pending += i32(directory, 0x4C)
            while (pending.isNotEmpty()) {
                val id = pending.removeLast()
                if (id == NO_STREAM || id !in 1 until entryCount || seen[id]) continue
                seen[id] = true
                val base = id * DIRECTORY_ENTRY_SIZE
                pending += i32(directory, base + 0x44)
                pending += i32(directory, base + 0x48)
                if (directory[base + 0x42].toInt() != TYPE_STREAM) continue
                val name = entryName(directory, base) ?: continue
                // Version 3 files may leave junk in the high half of the size.
                val size = if (sectorShift == 9) u32(directory, base + 0x78) else i64(directory, base + 0x78)
                if (size < 0) continue
                streams.putIfAbsent(name, Entry(i32(directory, base + 0x74), size))
            }
            return Cfb(data, sectorSize, fat, miniFat, miniStream, miniCutoff, streams)
        }

        private fun entryName(directory: ByteArray, base: Int): String? {
            val nameBytes = u16(directory, base + 0x40)
            if (nameBytes < 2 || nameBytes > MAX_NAME_BYTES || nameBytes % 2 != 0) return null
            // The length counts the terminating zero.
            return String(directory, base, nameBytes - 2, Charsets.UTF_16LE)
        }

        /**
         * Follows the chain from [start] through [table] and joins its sectors of [unit] bytes. [size] trims
         * the result (null reads the whole chain). [sectorOffset] is 1 for regular sectors (sector 0 follows
         * the header) and 0 for the mini stream. Null if the chain is broken, loops, or runs past the end.
         */
        private fun readChain(
            source: ByteBuffer,
            start: Int,
            unit: Int,
            table: IntArray,
            size: Long?,
            sectorOffset: Int,
        ): ByteArray? {
            val limit = source.limit()
            if (size == 0L) return ByteArray(0)
            if (size != null && size > limit) return null
            val maxSectors = table.size
            val out = ByteArrayOutputStream(size?.toInt() ?: unit)
            val sector = ByteArray(unit)
            val reader = source.duplicate()
            // A sector met twice means the chain loops.
            val visited = BitSet(maxSectors)
            var current = start
            while (current != END_OF_CHAIN) {
                if (current < 0 || current >= maxSectors || visited.get(current)) return null
                visited.set(current)
                val offset = (current.toLong() + sectorOffset) * unit
                val available = (limit - offset).coerceAtMost(unit.toLong())
                if (available < unit) {
                    // The last sector of a file may be short; that is fine if the stream ends inside it.
                    val wanted = size ?: return null
                    val remaining = wanted - out.size()
                    if (available <= 0 || remaining > available) return null
                    reader.position(offset.toInt())
                    reader.get(sector, 0, remaining.toInt())
                    out.write(sector, 0, remaining.toInt())
                    return out.toByteArray()
                }
                reader.position(offset.toInt())
                reader.get(sector, 0, unit)
                out.write(sector, 0, unit)
                if (size != null && out.size() >= size) break
                current = table[current]
            }
            val bytes = out.toByteArray()
            return when {
                size == null -> bytes
                bytes.size < size -> null
                else -> bytes.copyOf(size.toInt())
            }
        }

        private fun isRegular(sector: Int): Boolean = (sector.toLong() and 0xFFFFFFFFL) < MAX_REGULAR_SECTOR

        private fun sectorStart(sector: Int, sectorSize: Int): Int = (sector + 1) * sectorSize

        private fun u16(buffer: ByteBuffer, at: Int): Int = buffer.getShort(at).toInt() and 0xFFFF

        internal fun u16(bytes: ByteArray, at: Int): Int =
            (bytes[at].toInt() and 0xFF) or ((bytes[at + 1].toInt() and 0xFF) shl 8)

        internal fun i32(bytes: ByteArray, at: Int): Int =
            (bytes[at].toInt() and 0xFF) or
                ((bytes[at + 1].toInt() and 0xFF) shl 8) or
                ((bytes[at + 2].toInt() and 0xFF) shl 16) or
                ((bytes[at + 3].toInt() and 0xFF) shl 24)

        internal fun u32(bytes: ByteArray, at: Int): Long = i32(bytes, at).toLong() and 0xFFFFFFFFL

        private fun i64(bytes: ByteArray, at: Int): Long = u32(bytes, at) or (u32(bytes, at + 4) shl 32)
    }
}
