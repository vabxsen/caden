package com.vabxsen.caden.data.markup

import android.graphics.RectF
import com.vabxsen.caden.data.db.MarkBoxes
import com.vabxsen.caden.data.db.MarkColor
import com.vabxsen.caden.data.db.PdfMark
import com.vabxsen.caden.data.db.PdfMarkDao
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Highlights and notes on PDFs, kept in Caden's database per file. They stay when a file leaves Recents, so
 * opening the same file again brings them back.
 */
@Singleton
class MarkRepository @Inject constructor(private val dao: PdfMarkDao) {

    fun marks(fileUri: String): Flow<List<PdfMark>> = dao.observe(fileUri)

    /** Highlights [text] ([boxes] in page points) on [page]; returns the new mark's id. */
    suspend fun add(fileUri: String, page: Int, boxes: List<RectF>, text: String, color: MarkColor, note: String? = null): Long =
        dao.insert(
            PdfMark(
                fileUri = fileUri,
                page = page,
                color = color,
                boxes = MarkBoxes.encode(boxes),
                text = text.take(MAX_TEXT),
                note = note?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_NOTE),
                createdAt = System.currentTimeMillis(),
            ),
        )

    suspend fun setColor(id: Long, color: MarkColor) = dao.setColor(id, color)

    /** Sets or (with a blank [note]) removes a mark's note. */
    suspend fun setNote(id: Long, note: String?) = dao.setNote(id, note?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_NOTE))

    suspend fun delete(id: Long) = dao.delete(id)

    /** Puts back a deleted [mark] as it was, id and all (ids are never reused), for Undo. */
    suspend fun restore(mark: PdfMark) {
        dao.insert(mark)
    }

    companion object {
        /** Longer selections keep only this much of their text (their boxes are kept whole). */
        const val MAX_TEXT = 10_000

        /** A note is cut at this many characters. */
        const val MAX_NOTE = 2_000
    }
}
