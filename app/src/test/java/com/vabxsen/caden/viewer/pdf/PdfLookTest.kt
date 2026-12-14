package com.vabxsen.caden.viewer.pdf

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PdfLookTest {

    private val paper = Color(0xFF121316)
    private val ink = Color(0xFFF2F2F2)

    /** Applies row [row] of [matrix] to a grey pixel of [value] (0 to 255) in every channel. */
    private fun apply(matrix: FloatArray, row: Int, value: Float): Float {
        val offset = row * 5
        return (0..3).sumOf { matrix[offset + it].toDouble() * (if (it == 3) 255f else value) }.toFloat() + matrix[offset + 4]
    }

    @Test
    fun `dark page maps white paper to the background and black text to the text colour`() {
        val matrix = darkPageMatrix(paper, ink)
        assertEquals(paper.red * 255f, apply(matrix, 0, 255f), 0.5f)
        assertEquals(paper.green * 255f, apply(matrix, 1, 255f), 0.5f)
        assertEquals(paper.blue * 255f, apply(matrix, 2, 255f), 0.5f)
        assertEquals(ink.red * 255f, apply(matrix, 0, 0f), 0.5f)
        assertEquals(ink.blue * 255f, apply(matrix, 2, 0f), 0.5f)
    }

    @Test
    fun `dark page keeps transparency`() {
        val matrix = darkPageMatrix(paper, ink)
        assertEquals(255f, apply(matrix, 3, 128f), 0.01f)
        assertEquals(listOf(0f, 0f, 0f, 1f, 0f), matrix.drop(15))
    }

    @Test
    fun `matches are grouped by page in reading order`() {
        val matches = PdfMatches(
            listOf(PdfMatch(0, emptyList()), PdfMatch(2, emptyList()), PdfMatch(2, emptyList()), PdfMatch(5, emptyList())),
        )
        assertEquals(mapOf(0 to listOf(0), 2 to listOf(1, 2), 5 to listOf(3)), matches.byPage)
    }

    @Test
    fun `pages without matches have no highlights`() {
        val matches = PdfMatches(listOf(PdfMatch(1, emptyList())))
        assertNull(matches.highlightsFor(0, currentMatch = 0))
        assertNull((null as PdfMatches?).highlightsFor(1, currentMatch = 0))
    }
}
