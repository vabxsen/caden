package com.vabxsen.caden.viewer.pdf

import androidx.compose.runtime.Immutable

/**
 * How PDF pages are grouped on screen. One page per row (or per swipe), or, with [paired], two side by side
 * like an open book: the first page (the cover) on its own, then 2 and 3, 4 and 5, and so on.
 */
@Immutable
internal data class PdfSpreads(val pageCount: Int, val paired: Boolean) {

    /** How many rows (or swipes) the document takes. */
    val count: Int = if (paired && pageCount > 1) 1 + pageCount / 2 else pageCount

    /** The row that shows [page]. */
    fun spreadOf(page: Int): Int {
        val clamped = page.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
        return if (paired) (clamped + 1) / 2 else clamped
    }

    /** The pages in row [spread], left to right. */
    fun pages(spread: Int): IntRange = when {
        !paired -> spread..spread
        spread <= 0 -> 0..0
        else -> (2 * spread - 1)..minOf(2 * spread, pageCount - 1)
    }

    fun firstPage(spread: Int): Int = pages(spread).first

    /** The pages in rows [spreads], for rendering the ones on screen. */
    fun pagesIn(spreads: IntRange): IntRange =
        if (spreads.isEmpty()) IntRange.EMPTY else firstPage(spreads.first)..pages(spreads.last).last
}
