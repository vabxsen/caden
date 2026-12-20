package com.vabxsen.caden.viewer.pdf

import com.vabxsen.caden.data.db.MarkColor
import com.vabxsen.caden.data.db.PdfMark
import com.vabxsen.caden.data.markup.MarkRepository

/** Changes to undo, newest last. Past [limit] the oldest are forgotten. */
class UndoStack<T>(private val limit: Int = DEFAULT_LIMIT) {
    private val steps = ArrayDeque<T>()

    val canUndo: Boolean get() = steps.isNotEmpty()
    val size: Int get() = steps.size

    fun push(step: T) {
        steps.addLast(step)
        while (steps.size > limit) steps.removeFirst()
    }

    /** The newest change, taken off the stack; null when there is none. */
    fun pop(): T? = steps.removeLastOrNull()

    fun clear() = steps.clear()

    companion object {
        const val DEFAULT_LIMIT = 100
    }
}

/**
 * One change to a PDF's mark-up that Undo can take back, with what it takes to put things back as they were.
 * Form entries aren't here: a field is changed back by filling it in again.
 */
sealed interface MarkupStep {
    /** A highlight (or note) was added: undo deletes it. */
    data class MarkAdded(val id: Long) : MarkupStep

    /** A highlight was deleted: undo puts it back, id and all. */
    data class MarkDeleted(val mark: PdfMark) : MarkupStep

    data class MarkRecolored(val id: Long, val before: MarkColor) : MarkupStep

    /** A note was written, changed or removed; [before] is the note it had (null: none). */
    data class NoteChanged(val id: Long, val before: String?) : MarkupStep

    /** A new signature was placed: undo takes it off the page. */
    data class SignatureAdded(val id: Int) : MarkupStep

    /** A placed signature was moved, resized or removed: undo puts [before] back. */
    data class SignatureChanged(val before: PlacedSignature) : MarkupStep
}

/** What to record for each change, and how a change to the placed signatures is undone. Pure, for tests. */
internal object MarkupUndo {

    /** Recolouring [mark] to [color]; null if there is no such mark or it is that colour already. */
    fun recolor(mark: PdfMark?, color: MarkColor): MarkupStep? =
        if (mark == null || mark.color == color) null else MarkupStep.MarkRecolored(mark.id, mark.color)

    /** Setting [mark]'s note to [note] (blank removes it); null if nothing would change. */
    fun renote(mark: PdfMark?, note: String?): MarkupStep? {
        if (mark == null || normalNote(note) == mark.note) return null
        return MarkupStep.NoteChanged(mark.id, mark.note)
    }

    /** A note as [MarkRepository] keeps it. */
    fun normalNote(note: String?): String? = note?.trim()?.takeIf { it.isNotEmpty() }?.take(MarkRepository.MAX_NOTE)

    /** [items] with [item] back in the place of the one with its id, or added last if that one is gone. */
    fun <T> restore(items: List<T>, item: T, idOf: (T) -> Int): List<T> {
        val id = idOf(item)
        val index = items.indexOfFirst { idOf(it) == id }
        return if (index < 0) items + item else items.toMutableList().apply { set(index, item) }
    }

    /** [items] without the one with id [id]. */
    fun <T> remove(items: List<T>, id: Int, idOf: (T) -> Int): List<T> = items.filterNot { idOf(it) == id }
}
