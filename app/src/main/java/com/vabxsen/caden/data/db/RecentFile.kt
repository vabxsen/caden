package com.vabxsen.caden.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.vabxsen.caden.data.files.FileKind

/**
 * A file Caden has opened: what Recents, Starred and the type lists show, plus reading progress.
 * [uri] is one Caden can open again later: a URI with persisted read access, or an inbox copy.
 */
@Entity(
    tableName = "recent_files",
    indices = [Index("sourceUri"), Index("lastOpenedAt"), Index("type")],
)
data class RecentFile(
    @PrimaryKey val uri: String,
    val displayName: String,
    val type: FileKind,
    /** Null if the provider didn't say. */
    val sizeBytes: Long?,
    val lastOpenedAt: Long,
    val starred: Boolean = false,
    /**
     * Zero-based page (or slide) under the middle of the screen when the file was last read. For an EPUB,
     * which has no fixed pages, how far through the book it is, from 0 to 100, with [pageCount] 100.
     */
    val lastPage: Int? = null,
    val pageCount: Int? = null,
    /** PDF zoom, from Phase 5. */
    val zoom: Float? = null,
    /** True if [uri] points at a copy in `cacheDir/inbox`. */
    val isInboxCopy: Boolean = false,
    /** For an inbox copy: the URI it was copied from, so opening that URI again finds this row. */
    val sourceUri: String? = null,
    /** False once the user removes a starred file from Recents: it stays in Starred. */
    val inRecents: Boolean = true,
    /** EPUB, from Phase 6: where the reader was, as an EPUB CFI (it holds across screen sizes). */
    val position: String? = null,
)
