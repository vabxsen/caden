package com.vabxsen.caden.data.thumbs

import com.vabxsen.caden.data.files.ZipArchive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.ByteBuffer

class ZipArchiveTest {

    private val text = "Caden reads one entry at a time. ".repeat(200).toByteArray()
    private val photo = ByteArray(5000) { (it * 7).toByte() }
    private val archive = EpubCoverTest.zip(
        Triple("first.txt", text, false),
        Triple("pictures/Été.bin", photo, true),
        Triple("last.txt", "end".toByteArray(), false),
    )

    @Test
    fun readsStoredAndDeflatedEntries() {
        val zip = ZipArchive.read(ByteBuffer.wrap(archive))!!
        assertEquals(setOf("first.txt", "pictures/Été.bin", "last.txt"), zip.names)
        assertArrayEquals(text, zip.read("first.txt", 1 shl 20))
        assertArrayEquals(photo, zip.read("pictures/Été.bin", 1 shl 20))
        assertArrayEquals("end".toByteArray(), zip.read("LAST.TXT", 100))
    }

    @Test
    fun limitsAndMissingEntries() {
        val zip = ZipArchive.read(ByteBuffer.wrap(archive))!!
        assertNull(zip.read("first.txt", 100))
        assertNull(zip.read("missing.txt", 100))
    }

    @Test
    fun notAZip() {
        assertNull(ZipArchive.read(ByteBuffer.wrap(ByteArray(10))))
        assertNull(ZipArchive.read(ByteBuffer.wrap("%PDF-1.7 not a zip at all, just text".toByteArray())))
        // Cut off before its central directory.
        assertNull(ZipArchive.read(ByteBuffer.wrap(archive.copyOf(archive.size / 2))))
    }

    @Test
    fun brokenLocalHeaderReadsAsMissing() {
        val damaged = archive.copyOf()
        damaged[0] = 0 // The first entry's local header signature.
        val zip = ZipArchive.read(ByteBuffer.wrap(damaged))!!
        assertNull(zip.read("first.txt", 1 shl 20))
        assertArrayEquals("end".toByteArray(), zip.read("last.txt", 100))
    }
}
