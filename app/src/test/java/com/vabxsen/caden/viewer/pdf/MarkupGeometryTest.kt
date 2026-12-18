package com.vabxsen.caden.viewer.pdf

import com.vabxsen.caden.data.markup.Signature
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkupGeometryTest {

    private val pageWidth = 612f
    private val pageHeight = 792f

    @Test
    fun noteGoesBelowItsPassageInABoxThatFitsIt() {
        val passage = listOf(PageBox(50f, 100f, 400f, 112f), PageBox(50f, 114f, 300f, 126f))
        val layout = MarkupGeometry.noteLayout(passage, "Short note", pageWidth, pageHeight)
        val box = layout.box
        assertEquals(listOf("Short note"), layout.lines.map { it.text })
        assertEquals(50f, box.left, 0f)
        assertEquals(MarkupGeometry.lineBoxWidth("Short note"), box.width, 0.01f)
        assertEquals(126f + MarkupGeometry.NOTE_GAP_POINTS, box.top, 0.01f)
        assertEquals(MarkupGeometry.noteHeight(1), box.height, 0.01f)
    }

    @Test
    fun noteGoesAboveWhenThereIsNoRoomBelow() {
        val passage = listOf(PageBox(50f, 760f, 200f, 772f))
        val box = MarkupGeometry.noteLayout(passage, "Near the bottom", pageWidth, pageHeight).box
        assertTrue(box.bottom <= 760f)
    }

    @Test
    fun noteStaysOnThePage() {
        val passage = listOf(PageBox(560f, 300f, 600f, 312f))
        val box = MarkupGeometry.noteLayout(passage, "x".repeat(400), pageWidth, pageHeight).box
        assertTrue(box.left >= MarkupGeometry.NOTE_MARGIN_POINTS)
        assertTrue(box.right <= pageWidth - MarkupGeometry.NOTE_MARGIN_POINTS + 0.01f)
        assertTrue(box.top >= 0f && box.bottom <= pageHeight)
    }

    @Test
    fun eachLineGetsItsOwnBoxStackedWithBordersShared() {
        val passage = listOf(PageBox(50f, 100f, 250f, 112f))
        val text = "Ask which two days the quay closes, and whether the rail work moves the Friday containers."
        val layout = MarkupGeometry.noteLayout(passage, text, pageWidth, pageHeight)
        assertTrue(layout.lines.size > 1)
        layout.lines.zipWithNext { above, below ->
            assertEquals(above.box.bottom - MarkupGeometry.NOTE_BORDER_POINTS, below.box.top, 0.01f)
        }
        layout.lines.forEach { line ->
            assertEquals(MarkupGeometry.lineBoxWidth(line.text), line.box.width, 0.01f)
            // At the next size up (12pt) the line no longer fits inside the borders, so Android stays at 10pt.
            assertTrue(MarkupGeometry.textWidth(line.text, 12f) > line.box.width - 2 * MarkupGeometry.NOTE_BORDER_POINTS)
        }
        assertEquals(layout.lines.last().box.bottom, layout.box.bottom, 0.01f)
    }

    @Test
    fun longNotesWrapAtSpacesWithinTheWidth() {
        val text = "Ask which two days the quay closes, and whether the rail work moves the Friday containers."
        val lines = MarkupGeometry.noteLines(text, 150f)
        assertTrue(lines.size > 1)
        lines.forEach { assertTrue(MarkupGeometry.textWidth(it, MarkupGeometry.NOTE_FONT_POINTS) <= 150f) }
        assertEquals(text, lines.joinToString(" "))
    }

    @Test
    fun ownLineBreaksAreKeptAndLongWordsAreBroken() {
        assertEquals(listOf("one", "two", "three"), MarkupGeometry.noteLines("one\ntwo\nthree", 200f))
        val word = MarkupGeometry.noteLines("w".repeat(40), 100f)
        assertTrue(word.size > 1)
        assertEquals("w".repeat(40), word.joinToString(""))
    }

    @Test
    fun helveticaWidthsMatchTheFont() {
        // Measured from the box Android drew: this line fills 158pt at 9.11pt.
        assertEquals(17.342f, MarkupGeometry.textWidth("Check the dates with the harbour office", 1f), 0.001f)
    }

    @Test
    fun smoothingKeepsTheEndsAndRoundsTheCorners() {
        val points = listOf(0f, 0f, 10f, 0f, 10f, 10f)
        val smooth = MarkupGeometry.smooth(points)
        assertEquals(listOf(0f, 0f), smooth.take(2))
        assertEquals(listOf(10f, 10f), smooth.takeLast(2))
        assertTrue(smooth.size > points.size)
        // The corner at (10, 0) is cut: no point of the curve reaches it.
        for (i in smooth.indices step 2) assertTrue(!(smooth[i] == 10f && smooth[i + 1] == 0f))
    }

    @Test
    fun inkShapesAllWindTheSameWay() {
        val signature = Signature(
            aspectRatio = 3f,
            strokeWidth = 0.05f,
            strokes = listOf(listOf(0.1f, 0.5f, 0.3f, 0.2f, 0.5f, 0.8f, 0.9f, 0.4f), listOf(0.5f, 0.5f)),
        )
        val shapes = MarkupGeometry.inkShapes(signature, PageBox(100f, 200f, 400f, 300f))
        assertTrue(shapes.isNotEmpty())
        shapes.forEach { polygon ->
            assertTrue(MarkupGeometry.signedArea(polygon) > 0f)
            for (i in polygon.indices step 2) {
                assertTrue(polygon[i] in 90f..410f && polygon[i + 1] in 190f..310f)
            }
        }
    }

    @Test
    fun windingIsFixed() {
        val clockwise = floatArrayOf(0f, 0f, 0f, 10f, 10f, 10f, 10f, 0f)
        val counter = floatArrayOf(0f, 0f, 10f, 0f, 10f, 10f, 0f, 10f)
        assertEquals(
            MarkupGeometry.signedArea(MarkupGeometry.wound(clockwise)),
            MarkupGeometry.signedArea(MarkupGeometry.wound(counter)),
            0.001f,
        )
    }

    @Test
    fun straightLinesSimplifyToTheirEnds() {
        val points = listOf(0f, 0f, 1f, 1f, 2f, 2f, 3f, 3.01f, 4f, 4f)
        val kept = MarkupGeometry.simplify(points, tolerance = 0.1f)
        assertEquals(4, kept.size)
    }
}
