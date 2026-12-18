package com.vabxsen.caden.data.markup

import com.vabxsen.caden.data.db.MarkBoxes
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkupDataTest {

    @Test
    fun boxesRoundTrip() {
        val boxes = listOf(floatArrayOf(10f, 20.5f, 110.25f, 32f), floatArrayOf(10f, 34f, 60.125f, 46f))
        val text = MarkBoxes.encodeValues(boxes)
        assertEquals("10.00,20.50,110.25,32.00;10.00,34.00,60.13,46.00", text)
        val decoded = MarkBoxes.decodeValues(text)
        assertEquals(2, decoded.size)
        assertArrayEquals(floatArrayOf(10f, 20.5f, 110.25f, 32f), decoded[0], 0.001f)
    }

    @Test
    fun badBoxesAreSkipped() {
        val decoded = MarkBoxes.decodeValues("1,2,3;x,1,2,3;5,5,5,9;NaN,1,2,3;1,2,30,40;;")
        assertEquals(1, decoded.size)
        assertArrayEquals(floatArrayOf(1f, 2f, 30f, 40f), decoded[0], 0f)
    }

    @Test
    fun signatureIsScaledToItsInk() {
        // A line from (100, 50) to (300, 150) with a 10 px pen.
        val signature = Signature.fromPoints(listOf(listOf(100f, 50f, 300f, 150f)), pen = 10f)!!
        // The box is the ink plus half a pen each side: 210 × 110.
        assertEquals(210f / 110f, signature.aspectRatio, 0.0001f)
        assertEquals(10f / 110f, signature.strokeWidth, 0.0001f)
        val stroke = signature.strokes.single()
        assertEquals(5f / 210f, stroke[0], 0.0001f)
        assertEquals(5f / 110f, stroke[1], 0.0001f)
        assertEquals(205f / 210f, stroke[2], 0.0001f)
        assertEquals(105f / 110f, stroke[3], 0.0001f)
        assertTrue(signature.isValid)
    }

    @Test
    fun aDotIsASignatureButNothingIsNot() {
        assertNull(Signature.fromPoints(emptyList(), pen = 4f))
        assertNull(Signature.fromPoints(listOf(listOf(1f)), pen = 4f))
        val dot = Signature.fromPoints(listOf(listOf(20f, 20f)), pen = 4f)!!
        assertEquals(1f, dot.aspectRatio, 0.0001f)
        assertEquals(1f, dot.strokeWidth, 0.0001f)
    }

    @Test
    fun savedSignatureRoundTrips() {
        val signature = Signature(aspectRatio = 3f, strokeWidth = 0.05f, strokes = listOf(listOf(0f, 0.5f, 1f, 0.25f)))
        assertEquals(signature, Signature.decodeOrNull(Signature.encode(signature)))
    }

    @Test
    fun damagedSignatureFilesAreIgnored() {
        assertNull(Signature.decodeOrNull(""))
        assertNull(Signature.decodeOrNull("{\"aspectRatio\": 2.0, \"strokeWidth\""))
        assertNull(Signature.decodeOrNull("[1, 2, 3]"))
        // Parses, but there is nothing to draw, or the proportions are impossible.
        assertNull(Signature.decodeOrNull("""{"aspectRatio": 2.0, "strokeWidth": 0.1, "strokes": [[0.5]]}"""))
        assertNull(Signature.decodeOrNull("""{"aspectRatio": 0.0, "strokeWidth": 0.1, "strokes": [[0.5, 0.5]]}"""))
        assertNull(Signature.decodeOrNull("""{"aspectRatio": 2.0, "strokeWidth": -1.0, "strokes": [[0.5, 0.5]]}"""))
    }

    @Test
    fun newerSignatureFilesStillRead() {
        val text = """{"aspectRatio": 2.0, "strokeWidth": 0.1, "strokes": [[0.0, 0.0, 1.0, 1.0]], "colour": "ink"}"""
        assertEquals(2f, Signature.decodeOrNull(text)!!.aspectRatio, 0.0001f)
    }
}
