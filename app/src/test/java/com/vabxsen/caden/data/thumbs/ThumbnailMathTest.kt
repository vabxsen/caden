package com.vabxsen.caden.data.thumbs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ThumbnailMathTest {

    @Test
    fun keysAreStableAndPrivate() {
        val uri = "content://com.android.providers.downloads.documents/document/42"
        val key = ThumbnailMath.key(uri, 1024)
        assertEquals(key, ThumbnailMath.key(uri, 1024))
        assertEquals(32, key.length)
        assert(key.all { it in '0'..'9' || it in 'a'..'f' })
        assertNotEquals(key, ThumbnailMath.key(uri, 1025))
        assertNotEquals(key, ThumbnailMath.key(uri, null))
        assertNotEquals(key, ThumbnailMath.key("$uri/2", 1024))
    }

    @Test
    fun topOfAPage() {
        // A4 portrait: 480 wide, cut to a square.
        assertEquals(ThumbnailSize(480, 480, 480f / 595), ThumbnailMath.topOf(595, 842, 480))
        // A4 landscape: the whole page fits.
        assertEquals(ThumbnailSize(480, 339, 480f / 842), ThumbnailMath.topOf(842, 595, 480))
        assertNull(ThumbnailMath.topOf(0, 842, 480))
    }

    @Test
    fun sampleSizes() {
        assertEquals(8, ThumbnailMath.sampleSize(4000, 6000, 480, 4_000_000))
        assertEquals(1, ThumbnailMath.sampleSize(600, 900, 480, 4_000_000))
        // Very tall: decoded smaller than the width alone would allow.
        assertEquals(4, ThumbnailMath.sampleSize(500, 50_000, 480, 4_000_000))
        assertEquals(1, ThumbnailMath.sampleSize(0, 10, 480, 4_000_000))
    }
}
