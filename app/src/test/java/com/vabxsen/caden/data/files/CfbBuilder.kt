package com.vabxsen.caden.data.files

import java.io.ByteArrayOutputStream

/**
 * Writes small but valid Compound File Binary (version 3) files for tests: top-level streams only, small ones
 * in the mini stream, large ones in regular sectors, with a FAT of up to 109 sectors (no DIFAT).
 */
internal object CfbBuilder {

    private const val SECTOR = 512
    private const val MINI_SECTOR = 64
    private const val MINI_CUTOFF = 4096
    private const val PER_FAT_SECTOR = SECTOR / 4
    private const val ENTRY = 128

    private const val FREE = -1
    private const val END = -2
    private const val FAT_SECTOR = -3

    fun build(streams: Map<String, ByteArray>): ByteArray {
        val names = streams.keys.toList()
        val small = names.filter { streams.getValue(it).size < MINI_CUTOFF }
        val large = names.filter { streams.getValue(it).size >= MINI_CUTOFF }

        // The mini stream and its FAT.
        val miniStream = ByteArrayOutputStream()
        val miniFat = ArrayList<Int>()
        val miniStart = HashMap<String, Int>()
        for (name in small) {
            val bytes = streams.getValue(name)
            val count = sectorsFor(bytes.size, MINI_SECTOR)
            miniStart[name] = if (count == 0) END else miniFat.size
            for (i in 0 until count) miniFat += if (i == count - 1) END else miniFat.size + 1
            miniStream.write(bytes)
            miniStream.write(ByteArray(count * MINI_SECTOR - bytes.size))
        }
        val miniBytes = miniStream.toByteArray()

        // Sector layout: large streams, mini stream, mini FAT, directory, FAT.
        val chains = ArrayList<Pair<Int, Int>>() // first sector, sector count
        var next = 0
        val largeStart = HashMap<String, Int>()
        for (name in large) {
            val count = sectorsFor(streams.getValue(name).size, SECTOR)
            largeStart[name] = next
            chains += next to count
            next += count
        }
        val miniStreamSectors = sectorsFor(miniBytes.size, SECTOR)
        val miniStreamStart = if (miniStreamSectors == 0) END else next
        if (miniStreamSectors > 0) chains += next to miniStreamSectors
        next += miniStreamSectors
        val miniFatSectors = sectorsFor(miniFat.size * 4, SECTOR)
        val miniFatStart = if (miniFatSectors == 0) END else next
        if (miniFatSectors > 0) chains += next to miniFatSectors
        next += miniFatSectors
        val directorySectors = sectorsFor((names.size + 1) * ENTRY, SECTOR)
        val directoryStart = next
        chains += next to directorySectors
        next += directorySectors
        var fatSectors = 1
        while (fatSectors * PER_FAT_SECTOR < next + fatSectors) fatSectors++
        require(fatSectors <= 109) { "too big for a test file" }
        val fatStart = next
        val total = next + fatSectors

        val fat = IntArray(fatSectors * PER_FAT_SECTOR) { FREE }
        for ((start, count) in chains) {
            for (i in 0 until count) fat[start + i] = if (i == count - 1) END else start + i + 1
        }
        for (i in 0 until fatSectors) fat[fatStart + i] = FAT_SECTOR

        // Directory: the root, then one entry per stream, chained through right siblings.
        val directory = ByteArray(directorySectors * SECTOR)
        entry(directory, 0, "Root Entry", type = 5, child = if (names.isEmpty()) -1 else 1, right = -1,
            start = miniStreamStart, size = miniBytes.size.toLong())
        names.forEachIndexed { index, name ->
            val id = index + 1
            val start = largeStart[name] ?: miniStart.getValue(name)
            entry(directory, id, name, type = 2, child = -1, right = if (id < names.size) id + 1 else -1,
                start = start, size = streams.getValue(name).size.toLong())
        }
        for (id in names.size + 1 until directory.size / ENTRY) {
            val base = id * ENTRY
            putInt(directory, base + 0x44, -1)
            putInt(directory, base + 0x48, -1)
            putInt(directory, base + 0x4C, -1)
        }

        val header = ByteArray(SECTOR)
        byteArrayOf(
            0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0xA1.toByte(), 0xB1.toByte(), 0x1A, 0xE1.toByte(),
        ).copyInto(header)
        putShort(header, 0x18, 0x3E)
        putShort(header, 0x1A, 3)
        putShort(header, 0x1C, 0xFFFE)
        putShort(header, 0x1E, 9)
        putShort(header, 0x20, 6)
        putInt(header, 0x2C, fatSectors)
        putInt(header, 0x30, directoryStart)
        putInt(header, 0x38, MINI_CUTOFF)
        putInt(header, 0x3C, miniFatStart)
        putInt(header, 0x40, miniFatSectors)
        putInt(header, 0x44, END)
        putInt(header, 0x48, 0)
        for (i in 0 until 109) putInt(header, 0x4C + i * 4, if (i < fatSectors) fatStart + i else FREE)

        val out = ByteArrayOutputStream((total + 1) * SECTOR)
        out.write(header)
        for (name in large) out.write(padded(streams.getValue(name)))
        out.write(padded(miniBytes))
        out.write(padded(ByteArray(miniFat.size * 4).also { bytes -> miniFat.forEachIndexed { i, v -> putInt(bytes, i * 4, v) } }))
        out.write(directory)
        out.write(ByteArray(fat.size * 4).also { bytes -> fat.forEachIndexed { i, v -> putInt(bytes, i * 4, v) } })
        return out.toByteArray()
    }

    private fun entry(
        directory: ByteArray,
        id: Int,
        name: String,
        type: Int,
        child: Int,
        right: Int,
        start: Int,
        size: Long,
    ) {
        val base = id * ENTRY
        val nameBytes = name.toByteArray(Charsets.UTF_16LE)
        nameBytes.copyInto(directory, base)
        putShort(directory, base + 0x40, nameBytes.size + 2)
        directory[base + 0x42] = type.toByte()
        directory[base + 0x43] = 1
        putInt(directory, base + 0x44, -1)
        putInt(directory, base + 0x48, right)
        putInt(directory, base + 0x4C, child)
        putInt(directory, base + 0x74, start)
        putInt(directory, base + 0x78, size.toInt())
    }

    private fun sectorsFor(bytes: Int, unit: Int): Int = (bytes + unit - 1) / unit

    private fun padded(bytes: ByteArray): ByteArray = bytes.copyOf(sectorsFor(bytes.size, SECTOR) * SECTOR)

    fun putShort(bytes: ByteArray, at: Int, value: Int) {
        bytes[at] = value.toByte()
        bytes[at + 1] = (value shr 8).toByte()
    }

    fun putInt(bytes: ByteArray, at: Int, value: Int) {
        for (i in 0 until 4) bytes[at + i] = (value shr (8 * i)).toByte()
    }
}
