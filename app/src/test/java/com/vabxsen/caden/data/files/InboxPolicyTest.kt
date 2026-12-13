package com.vabxsen.caden.data.files

import com.vabxsen.caden.data.files.InboxPolicy.Entry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InboxPolicyTest {

    private fun entry(key: String, bytes: Long, lastUsed: Long, starred: Boolean = false) =
        Entry(key, bytes, lastUsed, starred)

    @Test
    fun underCap_deletesNothing() {
        val entries = listOf(entry("a", 400, 1), entry("b", 500, 2))
        assertTrue(InboxPolicy.evictions(entries, capBytes = 1000).isEmpty())
    }

    @Test
    fun exactlyAtCap_deletesNothing() {
        val entries = listOf(entry("a", 500, 1), entry("b", 500, 2))
        assertTrue(InboxPolicy.evictions(entries, capBytes = 1000).isEmpty())
    }

    @Test
    fun overCap_deletesOldestFirstUntilItFits() {
        val entries = listOf(entry("new", 400, 30), entry("old", 400, 10), entry("mid", 400, 20))
        assertEquals(listOf("old", "mid"), InboxPolicy.evictions(entries, capBytes = 500))
    }

    @Test
    fun overCap_stopsAsSoonAsItFits() {
        val entries = listOf(entry("a", 300, 1), entry("b", 300, 2), entry("c", 300, 3))
        assertEquals(listOf("a"), InboxPolicy.evictions(entries, capBytes = 600))
    }

    @Test
    fun starredCopiesGoAfterUnstarredOnes() {
        val entries = listOf(
            entry("oldStarred", 400, 1, starred = true),
            entry("newer", 400, 5),
            entry("newest", 400, 9),
        )
        assertEquals(listOf("newer"), InboxPolicy.evictions(entries, capBytes = 800))
        assertEquals(listOf("newer", "newest", "oldStarred"), InboxPolicy.evictions(entries, capBytes = 0))
    }

    @Test
    fun keptKeyIsNeverDeleted() {
        val entries = listOf(entry("opening", 900, 1), entry("other", 200, 2))
        assertEquals(listOf("other"), InboxPolicy.evictions(entries, capBytes = 500, keep = setOf("opening")))
    }

    @Test
    fun defaultCapIsOneGigabyte() {
        val gigabyte = 1024L * 1024 * 1024
        assertEquals(gigabyte, InboxPolicy.CAP_BYTES)
        assertTrue(InboxPolicy.evictions(listOf(entry("a", gigabyte, 1))).isEmpty())
        assertEquals(listOf("a"), InboxPolicy.evictions(listOf(entry("a", gigabyte, 1), entry("b", 1, 2))))
    }

    @Test
    fun safeFileName_replacesUnsafeCharacters() {
        assertEquals("a_b_c.pdf", InboxPolicy.safeFileName("a/b\\c.pdf", "pdf"))
        assertEquals("what_.pdf", InboxPolicy.safeFileName("what?.pdf", "pdf"))
    }

    @Test
    fun safeFileName_neverStartsWithADot() {
        assertEquals("hidden.pdf", InboxPolicy.safeFileName("..hidden.pdf", "pdf"))
        assertEquals("document.pdf", InboxPolicy.safeFileName("..", "pdf"))
    }

    @Test
    fun safeFileName_fallsBackWhenBlank() {
        assertEquals("document.docx", InboxPolicy.safeFileName("   ", "docx"))
    }

    @Test
    fun safeFileName_shortensLongNamesButKeepsTheExtension() {
        val name = InboxPolicy.safeFileName("x".repeat(300) + ".xlsx", "xlsx")
        assertEquals(120, name.length)
        assertTrue(name.endsWith(".xlsx"))
    }

    @Test
    fun safeFileName_keepsNamesWithoutExtension() {
        assertEquals("letter-download", InboxPolicy.safeFileName("letter-download", "docx"))
    }
}
