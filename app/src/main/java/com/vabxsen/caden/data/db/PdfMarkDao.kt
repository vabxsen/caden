package com.vabxsen.caden.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PdfMarkDao {

    /** A file's highlights and notes, oldest first; updates live. */
    @Query("SELECT * FROM pdf_marks WHERE fileUri = :fileUri ORDER BY id")
    fun observe(fileUri: String): Flow<List<PdfMark>>

    @Insert
    suspend fun insert(mark: PdfMark): Long

    @Query("UPDATE pdf_marks SET color = :color WHERE id = :id")
    suspend fun setColor(id: Long, color: MarkColor)

    @Query("UPDATE pdf_marks SET note = :note WHERE id = :id")
    suspend fun setNote(id: Long, note: String?)

    @Query("DELETE FROM pdf_marks WHERE id = :id")
    suspend fun delete(id: Long)
}
