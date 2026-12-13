package com.vabxsen.caden.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.vabxsen.caden.data.files.FileKind
import kotlinx.coroutines.flow.Flow

@Dao
interface RecentFileDao {

    /** Most recently opened first. */
    @Query("SELECT * FROM recent_files WHERE inRecents = 1 ORDER BY lastOpenedAt DESC LIMIT :limit")
    fun recents(limit: Int): Flow<List<RecentFile>>

    /** Every known file of one type, most recently opened first. */
    @Query("SELECT * FROM recent_files WHERE type = :type ORDER BY lastOpenedAt DESC")
    fun byType(type: FileKind): Flow<List<RecentFile>>

    @Query("SELECT * FROM recent_files WHERE starred = 1 ORDER BY lastOpenedAt DESC")
    fun starred(): Flow<List<RecentFile>>

    @Query("SELECT * FROM recent_files WHERE uri = :uri")
    fun observe(uri: String): Flow<RecentFile?>

    @Query("SELECT * FROM recent_files WHERE uri = :uri")
    suspend fun get(uri: String): RecentFile?

    /** The row for [uri] itself, or for an inbox copy made from it. */
    @Query("SELECT * FROM recent_files WHERE uri = :uri OR sourceUri = :uri ORDER BY lastOpenedAt DESC LIMIT 1")
    suspend fun findByUri(uri: String): RecentFile?

    /** The same file reached through a different URI (some apps hand out a new one each time). */
    @Query(
        "SELECT * FROM recent_files WHERE displayName = :name AND sizeBytes = :size AND type = :type " +
            "ORDER BY lastOpenedAt DESC LIMIT 1",
    )
    suspend fun findByNameAndSize(name: String, size: Long, type: FileKind): RecentFile?

    @Query("SELECT * FROM recent_files WHERE isInboxCopy = 1")
    suspend fun inboxCopies(): List<RecentFile>

    @Upsert
    suspend fun upsert(file: RecentFile)

    @Query("UPDATE recent_files SET lastPage = :page, zoom = :zoom WHERE uri = :uri")
    suspend fun updateProgress(uri: String, page: Int, zoom: Float?)

    @Query("UPDATE recent_files SET starred = :starred WHERE uri = :uri")
    suspend fun setStarred(uri: String, starred: Boolean)

    @Query("UPDATE recent_files SET inRecents = 0 WHERE uri = :uri")
    suspend fun hideFromRecents(uri: String)

    @Query("DELETE FROM recent_files WHERE uri = :uri")
    suspend fun delete(uri: String)
}
