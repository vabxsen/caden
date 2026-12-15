package com.vabxsen.caden.data.files

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CfbTest {

    private val small = "short stream".toByteArray()
    private val large = ByteArray(10_000) { (it % 251).toByte() }

    @Test
    fun readsSmallAndLargeStreams() {
        val cfb = Cfb.parse(CfbBuilder.build(mapOf("Small" to small, "Large" to large)))!!
        assertEquals(setOf("Small", "Large"), cfb.streamNames)
        // Under 4096 bytes: read from the mini stream.
        assertArrayEquals(small, cfb.stream("Small"))
        // From regular sectors.
        assertArrayEquals(large, cfb.stream("Large"))
        assertNull(cfb.stream("Missing"))
    }

    @Test
    fun readsAnEmptyStream() {
        val cfb = Cfb.parse(CfbBuilder.build(mapOf("Empty" to ByteArray(0))))!!
        assertArrayEquals(ByteArray(0), cfb.stream("Empty"))
    }

    @Test
    fun recognisesTheSignature() {
        val bytes = CfbBuilder.build(mapOf("A" to small))
        assertTrue(Cfb.isCfb(bytes))
        assertFalse(Cfb.isCfb("PK\u0003\u0004".toByteArray()))
        assertFalse(Cfb.isCfb(bytes, length = 4))
    }

    @Test
    fun rejectsOtherFiles() {
        assertNull(Cfb.parse(ByteArray(0)))
        assertNull(Cfb.parse("%PDF-1.7".toByteArray()))
        assertNull(Cfb.parse(ByteArray(2048)))
    }

    @Test
    fun truncatedFileReadsAsNull() {
        val bytes = CfbBuilder.build(mapOf("Large" to large))
        // The directory and FAT sit at the end, so cutting the file loses them.
        assertNull(Cfb.parse(bytes, length = bytes.size / 2))
        // Only the header.
        assertNull(Cfb.parse(bytes, length = 512))
    }

    @Test
    fun loopingFatChainIsNotAHang() {
        val bytes = CfbBuilder.build(mapOf("Large" to large))
        val cfb = Cfb.parse(bytes)!!
        // Point the first sector of the large stream at itself.
        val fatSector = Cfb.i32(bytes, 0x4C)
        CfbBuilder.putInt(bytes, (fatSector + 1) * 512, 0)
        assertNull(Cfb.parse(bytes)?.stream("Large"))
        // The copy parsed before the change still reads.
        assertEquals(large.size, cfb.stream("Large")?.size)
    }

    @Test
    fun brokenSectorNumbersAreNull() {
        val bytes = CfbBuilder.build(mapOf("Small" to small))
        // A directory that starts far past the end of the file.
        CfbBuilder.putInt(bytes, 0x30, 1_000_000)
        assertNull(Cfb.parse(bytes))
        // An unknown sector size.
        val other = CfbBuilder.build(mapOf("Small" to small))
        CfbBuilder.putShort(other, 0x1E, 10)
        assertNull(Cfb.parse(other))
    }
}
