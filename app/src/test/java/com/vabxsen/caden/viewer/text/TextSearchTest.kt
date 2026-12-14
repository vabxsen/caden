package com.vabxsen.caden.viewer.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextSearchTest {

    @Test
    fun findsEveryMatch_ignoringCase() {
        val found = TextSearch.find(listOf("Apple apple", "no", "APPLE"), "apple")
        assertEquals(listOf(TextMatch(0, 0), TextMatch(0, 6), TextMatch(2, 0)), found.matches)
        assertEquals(5, found.queryLength)
        assertFalse(found.capped)
        assertEquals(mapOf(0 to listOf(0, 1), 2 to listOf(2)), found.byLine)
    }

    @Test
    fun matchesDoNotOverlap() {
        val found = TextSearch.find(listOf("aaaa"), "aa")
        assertEquals(listOf(TextMatch(0, 0), TextMatch(0, 2)), found.matches)
    }

    @Test
    fun emptyQuery_findsNothing() {
        assertTrue(TextSearch.find(listOf("abc"), "").matches.isEmpty())
    }

    @Test
    fun stopsAtTheCap() {
        val lines = List(TextSearch.MAX_MATCHES + 10) { "a" }
        val found = TextSearch.find(lines, "a")
        assertEquals(TextSearch.MAX_MATCHES, found.matches.size)
        assertTrue(found.capped)
    }
}
