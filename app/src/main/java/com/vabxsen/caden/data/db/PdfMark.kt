package com.vabxsen.caden.data.db

import android.graphics.RectF
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.Locale

/** The highlight colours: yellow, and Caden's PDF, Word and Excel colours. */
enum class MarkColor { YELLOW, PDF, WORD, EXCEL }

/**
 * A highlight on a PDF, with an optional note, kept inside Caden (Phase 8) and drawn over the page, so it works on
 * every device. "Save a copy" can write it into a new PDF where Android allows that.
 */
@Entity(tableName = "pdf_marks", indices = [Index("fileUri")])
data class PdfMark(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** The file's entry in Caden's library ([RecentFile.uri]), or the URI it was opened with if it has none. */
    val fileUri: String,
    /** Zero-based page. */
    val page: Int,
    val color: MarkColor,
    /** The highlighted lines' boxes in page points, written by [MarkBoxes.encode]. */
    val boxes: String,
    /** The highlighted text, for the list of highlights and Copy. */
    val text: String,
    val note: String? = null,
    val createdAt: Long,
)

/** Boxes in page points, stored as text: "left,top,right,bottom" for each box, separated by ";". */
object MarkBoxes {
    fun encode(boxes: List<RectF>): String = encodeValues(boxes.map { floatArrayOf(it.left, it.top, it.right, it.bottom) })

    /** The boxes in [text]; anything unreadable is skipped. */
    fun decode(text: String): List<RectF> = decodeValues(text).map { RectF(it[0], it[1], it[2], it[3]) }

    /** [encode] for plain left, top, right, bottom values. */
    internal fun encodeValues(boxes: List<FloatArray>): String = boxes.joinToString(";") { box ->
        box.joinToString(",") { String.format(Locale.ROOT, "%.2f", it) }
    }

    /** [decode] to plain left, top, right, bottom values: only finite boxes with some width and height. */
    internal fun decodeValues(text: String): List<FloatArray> = text.split(';').mapNotNull { part ->
        val values = part.split(',').mapNotNull { it.trim().toFloatOrNull() }
        if (values.size != 4 || values.any { !it.isFinite() }) return@mapNotNull null
        if (values[2] <= values[0] || values[3] <= values[1]) return@mapNotNull null
        values.toFloatArray()
    }
}
