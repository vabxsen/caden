package com.vabxsen.caden.viewer.pdf

import com.vabxsen.caden.data.db.MarkColor
import com.vabxsen.caden.data.db.PdfMark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkupUndoTest {

    private fun mark(id: Long = 7, color: MarkColor = MarkColor.YELLOW, note: String? = null) =
        PdfMark(id = id, fileUri = "content://f", page = 0, color = color, boxes = "1,2,3,4", text = "t", note = note, createdAt = 1)

    private data class Item(val id: Int, val x: Int)

    @Test
    fun `undo takes the newest change first and the stack forgets the oldest past its limit`() {
        val stack = UndoStack<Int>(limit = 3)
        assertFalse(stack.canUndo)
        (1..5).forEach(stack::push)
        assertEquals(3, stack.size)
        assertEquals(5, stack.pop())
        assertEquals(4, stack.pop())
        assertEquals(3, stack.pop())
        assertNull(stack.pop())
        assertFalse(stack.canUndo)
    }

    @Test
    fun `recolouring records the colour it had, and nothing when it doesn't change`() {
        assertEquals(MarkupStep.MarkRecolored(7, MarkColor.YELLOW), MarkupUndo.recolor(mark(), MarkColor.WORD))
        assertNull(MarkupUndo.recolor(mark(), MarkColor.YELLOW))
        assertNull(MarkupUndo.recolor(null, MarkColor.WORD))
    }

    @Test
    fun `a note change records the note it had, and nothing when the stored note stays the same`() {
        assertEquals(MarkupStep.NoteChanged(7, null), MarkupUndo.renote(mark(), "Check this"))
        assertEquals(MarkupStep.NoteChanged(7, "Old"), MarkupUndo.renote(mark(note = "Old"), "  "))
        // Kept trimmed, so surrounding spaces change nothing; a blank note on a mark without one changes nothing.
        assertNull(MarkupUndo.renote(mark(note = "Old"), "  Old "))
        assertNull(MarkupUndo.renote(mark(), ""))
    }

    @Test
    fun `undoing a move puts the signature back in its place, and undoing a removal adds it again`() {
        val items = listOf(Item(1, 10), Item(2, 20), Item(3, 30))
        assertEquals(listOf(Item(1, 10), Item(2, 99), Item(3, 30)), MarkupUndo.restore(items, Item(2, 99), Item::id))
        val removed = MarkupUndo.remove(items, 2, Item::id)
        assertEquals(listOf(Item(1, 10), Item(3, 30)), removed)
        assertEquals(listOf(Item(1, 10), Item(3, 30), Item(2, 20)), MarkupUndo.restore(removed, Item(2, 20), Item::id))
    }

    @Test
    fun `clear empties the stack`() {
        val stack = UndoStack<String>()
        stack.push("a")
        assertTrue(stack.canUndo)
        stack.clear()
        assertFalse(stack.canUndo)
    }
}
