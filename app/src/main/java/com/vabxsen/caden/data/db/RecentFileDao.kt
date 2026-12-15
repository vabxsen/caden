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

    /** Every known file of these types, most recently opened first. */
    @Query("SELECT * FROM recent_files WHERE type IN (:types) ORDER BY lastOpenedAt DESC")
    fun byTypes(types: List<FileKind>): Flow<List<RecentFile>>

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

    /**
     * Files in Recents or Starred whose name contains [query] (case-insensitive for ASCII letters).
     * The caller escapes `%`, `_` and `\` in [query] with a backslash.
     */
    @Query(
        "SELECT * FROM recent_files WHERE displayName LIKE '%' || :query || '%' ESCAPE '\\' " +
            "ORDER BY lastOpenedAt DESC LIMIT :limit",
    )
    fun searchByName(query: String, limit: Int): Flow<List<RecentFile>>

    /** Everything Recent shows, for Clear recents. */
    @Query("SELECT * FROM recent_files WHERE inRecents = 1")
    suspend fun inRecents(): List<RecentFile>

    /** Entries whose URI starts with [prefix]: files reached through one folder granted in Browse. */
    @Query("SELECT * FROM recent_files WHERE substr(uri, 1, length(:prefix)) = :prefix")
    suspend fun withUriPrefix(prefix: String): List<RecentFile>

    @Query("SELECT * FROM recent_files WHERE substr(uri, 1, length(:prefix)) = :prefix")
    fun observeWithUriPrefix(prefix: String): Flow<List<RecentFile>>

    @Upsert
    suspend fun upsert(file: RecentFile)

    @Query("UPDATE recent_files SET lastPage = :page, zoom = :zoom WHERE uri = :uri")
    suspend fun updateProgress(uri: String, page: Int, zoom: Float?)

    /** An EPUB's place: [percent] read (0 to 100) and its [position] (an EPUB CFI). */
    @Query("UPDATE recent_files SET lastPage = :percent, pageCount = 100, position = :position WHERE uri = :uri")
    suspend fun updateBookPosition(uri: String, percent: Int, position: String)

    @Query("UPDATE recent_files SET starred = :starred WHERE uri = :uri")
    suspend fun setStarred(uri: String, starred: Boolean)

    @Query("UPDATE recent_files SET inRecents = 0 WHERE uri = :uri")
    suspend fun hideFromRecents(uri: String)

    @Query("DELETE FROM recent_files WHERE uri = :uri")
    suspend fun delete(uri: String)
}
