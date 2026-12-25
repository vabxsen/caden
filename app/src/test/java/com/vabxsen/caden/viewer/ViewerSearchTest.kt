package com.vabxsen.caden.viewer

import com.vabxsen.caden.viewer.pdf.PdfMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ViewerSearchTest {

    private fun matches(count: Int) = List(count) { PdfMatch(page = it, boxes = emptyList()) }

    @Test
    fun `next and previous wrap around`() {
        val search = ViewerSearch(open = true, current = 0, total = 3)
        assertEquals(1, search.neighbour(forward = true))
        assertEquals(2, search.neighbour(forward = false))
        assertEquals(0, search.copy(current = 2).neighbour(forward = true))
        // No current match yet (only matches before the page being read so far).
        assertEquals(0, search.copy(current = -1).neighbour(forward = true))
        assertEquals(2, search.copy(current = -1).neighbour(forward = false))
    }

    @Test
    fun `matches found later do not undo next`() {
        var search = ViewerSearch(open = true).withPdfMatches(matches(5), suggested = 0, capped = false, searching = true)
        assertEquals(0, search.current)
        repeat(3) { search = search.copy(current = search.neighbour(forward = true)) }
        search = search.withPdfMatches(matches(40), suggested = 0, capped = false, searching = true)
        assertEquals(3, search.current)
        assertEquals(40, search.total)
        assertEquals(3, search.withPdfMatches(matches(90), suggested = 0, capped = false, searching = false).current)
    }

    @Test
    fun `a new query starts again`() {
        val old = ViewerSearch(open = true).withPdfMatches(matches(5), suggested = 4, capped = false, searching = false)
        val fresh = old.withPdfMatches(emptyList(), suggested = -1, capped = false, searching = true)
        assertEquals(-1, fresh.current)
        assertEquals(0, fresh.total)
        assertNull(fresh.pdfMatches)
        assertEquals(2, fresh.withPdfMatches(matches(6), suggested = 2, capped = false, searching = true).current)
    }
}
