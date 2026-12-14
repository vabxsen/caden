package com.vabxsen.caden.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** A folder added in Browse. Caden holds persisted read access to [treeUri]. */
@Entity(tableName = "granted_folders")
data class GrantedFolder(
    @PrimaryKey val treeUri: String,
    val displayName: String,
    val addedAt: Long,
)

@Dao
interface GrantedFolderDao {

    /** Oldest first, so a new folder joins the end of the list. */
    @Query("SELECT * FROM granted_folders ORDER BY addedAt ASC")
    fun observeAll(): Flow<List<GrantedFolder>>

    @Query("SELECT * FROM granted_folders ORDER BY addedAt ASC")
    suspend fun all(): List<GrantedFolder>

    @Query("SELECT * FROM granted_folders WHERE treeUri = :treeUri")
    suspend fun get(treeUri: String): GrantedFolder?

    /** Adding a folder that is already there keeps its place in the list. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(folder: GrantedFolder)

    @Query("DELETE FROM granted_folders WHERE treeUri = :treeUri")
    suspend fun delete(treeUri: String)
}
