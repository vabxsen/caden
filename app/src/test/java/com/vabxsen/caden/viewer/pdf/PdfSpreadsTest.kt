package com.vabxsen.caden.viewer.pdf

import org.junit.Assert.assertEquals
import org.junit.Test

class PdfSpreadsTest {

    @Test
    fun singlePagesAreTheirOwnRows() {
        val spreads = PdfSpreads(pageCount = 5, paired = false)
        assertEquals(5, spreads.count)
        assertEquals(3..3, spreads.pages(3))
        assertEquals(3, spreads.spreadOf(3))
        assertEquals(1..3, spreads.pagesIn(1..3))
    }

    @Test
    fun pairsFollowTheFirstPage() {
        val even = PdfSpreads(pageCount = 6, paired = true)
        assertEquals(4, even.count)
        assertEquals(listOf(0..0, 1..2, 3..4, 5..5), (0 until even.count).map { even.pages(it) })
        assertEquals(listOf(0, 1, 1, 2, 2, 3), (0 until 6).map { even.spreadOf(it) })

        val odd = PdfSpreads(pageCount = 5, paired = true)
        assertEquals(3, odd.count)
        assertEquals(listOf(0..0, 1..2, 3..4), (0 until odd.count).map { odd.pages(it) })
        assertEquals(1..4, odd.pagesIn(1..2))
        assertEquals(IntRange.EMPTY, odd.pagesIn(IntRange.EMPTY))
    }

    @Test
    fun oneOrTwoPages() {
        assertEquals(1, PdfSpreads(1, paired = true).count)
        assertEquals(0..0, PdfSpreads(1, paired = true).pages(0))
        val two = PdfSpreads(2, paired = true)
        assertEquals(2, two.count)
        assertEquals(listOf(0..0, 1..1), listOf(two.pages(0), two.pages(1)))
        // Out-of-range pages land on the nearest row.
        assertEquals(1, two.spreadOf(9))
        assertEquals(0, two.spreadOf(-3))
    }
}
