package com.vabxsen.caden.data.library

import androidx.core.net.toUri
import com.vabxsen.caden.data.db.RecentFile
import com.vabxsen.caden.data.db.RecentFileDao
import com.vabxsen.caden.data.files.FileError
import com.vabxsen.caden.data.files.FileKind
import com.vabxsen.caden.data.files.FileRepository
import com.vabxsen.caden.data.files.FileResult
import com.vabxsen.caden.data.files.FolderUris
import com.vabxsen.caden.data.files.InboxPolicy
import com.vabxsen.caden.data.files.OpenedFile
import com.vabxsen.caden.data.thumbs.ThumbnailRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** What happened when a file was added to Recents. */
sealed interface RecordResult {
    /** In Recents under [uri], which Caden can reopen later. */
    data class Recorded(val uri: String) : RecordResult

    /** Over 300 MB and borrowed from another app: opened, but it can't stay in Recents. */
    data object TooLarge : RecordResult

    /** Couldn't be kept (access lost while copying, say). */
    data object Failed : RecordResult
}

/** Recents, Starred and reading progress (Room), plus keeping each file reachable for later. */
@Singleton
class LibraryRepository @Inject constructor(
    private val dao: RecentFileDao,
    private val files: FileRepository,
    private val thumbnails: ThumbnailRepository,
) {
    /** Serialises adding files, so inbox copies and their clean-up never race. */
    private val recordLock = Mutex()

    fun recents(limit: Int = RECENTS_SHOWN): Flow<List<RecentFile>> = dao.recents(limit)

    fun starred(): Flow<List<RecentFile>> = dao.starred()

    fun byTypes(kinds: List<FileKind>): Flow<List<RecentFile>> = dao.byTypes(kinds)

    fun observe(uri: String): Flow<RecentFile?> = dao.observe(uri)

    /** Library entries for files opened from a folder granted in Browse. */
    fun underFolder(treeUri: String): Flow<List<RecentFile>> = dao.observeWithUriPrefix(FolderUris.documentPrefix(treeUri))

    suspend fun get(uri: String): RecentFile? = dao.get(uri)

    /**
     * The saved entry for a file being opened: by its URI, by the URI an inbox copy was made from, or else
     * by name and size (for apps that hand out a new URI each time).
     */
    suspend fun find(file: OpenedFile): RecentFile? {
        dao.findByUri(file.uri.toString())?.let { return it }
        val size = file.sizeBytes ?: return null
        val kind = file.kind ?: return null
        if (file.displayName.isBlank()) return null
        return dao.findByNameAndSize(file.displayName, size, kind)
    }

    /**
     * Adds a file that just opened to Recents, or moves it to the top. Keeps a way to reopen it: the existing
     * entry if it still works, else persisted access, else an inbox copy. Star and page carry over.
     */
    suspend fun recordOpen(file: OpenedFile, pageCount: Int?): RecordResult = withContext(Dispatchers.IO) {
        val kind = file.kind ?: return@withContext RecordResult.Failed
        recordLock.withLock {
            val now = System.currentTimeMillis()
            val openedUri = file.uri.toString()
            val match = find(file)
            if (match != null && isUsable(match, file)) {
                dao.upsert(
                    match.copy(
                        displayName = file.displayName.ifBlank { match.displayName },
                        type = kind,
                        sizeBytes = file.sizeBytes ?: match.sizeBytes,
                        lastOpenedAt = now,
                        pageCount = pageCount ?: match.pageCount,
                        inRecents = true,
                    ),
                )
                if (match.isInboxCopy) files.touchInboxCopy(match.uri.toUri())
                return@withLock RecordResult.Recorded(match.uri)
            }
            // A stale entry for this file (deleted copy, lost access, changed size): replace it.
            if (match != null) forget(match)

            val base = RecentFile(
                uri = openedUri,
                displayName = file.displayName,
                type = kind,
                sizeBytes = file.sizeBytes,
                lastOpenedAt = now,
                starred = match?.starred ?: false,
                lastPage = match?.lastPage,
                pageCount = pageCount ?: match?.pageCount,
                position = match?.position,
            )
            val entry = when {
                files.isInboxUri(file.uri) -> base.copy(isInboxCopy = true)
                files.persistReadAccess(file.uri) -> base
                else -> when (val copy = files.copyToInbox(file.uri, file.displayName, file.sizeBytes, kind)) {
                    is FileResult.Failure ->
                        return@withLock if (copy.error == FileError.TooLarge) RecordResult.TooLarge else RecordResult.Failed
                    is FileResult.Success ->
                        base.copy(uri = copy.value.toString(), isInboxCopy = true, sourceUri = openedUri)
                }
            }
            dao.upsert(entry)
            if (entry.isInboxCopy) trimInbox(keep = entry.uri)
            RecordResult.Recorded(entry.uri)
        }
    }

    /** A PDF's place. [zoom] replaces the saved one, null included, so pass the zoom in use. */
    suspend fun saveProgress(uri: String, page: Int, zoom: Float?) {
        dao.updateProgress(uri, page, zoom)
    }

    /** An EPUB's place: how far through it is ([percent], 0 to 100) and exactly where ([position], a CFI). */
    suspend fun saveBookPosition(uri: String, percent: Int, position: String) {
        dao.updateBookPosition(uri, percent.coerceIn(0, 100), position)
    }

    /** Unstarring a file that was already removed from Recents forgets it completely. */
    suspend fun setStarred(uri: String, starred: Boolean) {
        val entry = dao.get(uri) ?: return
        if (!starred && !entry.inRecents) forget(entry) else dao.setStarred(uri, starred)
    }

    /** A starred file stays in Starred; anything else is forgotten. */
    suspend fun removeFromRecents(uri: String) {
        val entry = dao.get(uri) ?: return
        if (entry.starred) dao.hideFromRecents(uri) else forget(entry)
    }

    /** Deletes the entry, its inbox copy, and the read access Caden kept for it. */
    suspend fun forget(uri: String) {
        dao.get(uri)?.let { forget(it) }
    }

    /** Settings, Clear recents: every file leaves Recent; starred files stay in Starred. */
    suspend fun clearRecents() = withContext(Dispatchers.IO) {
        recordLock.withLock {
            dao.inRecents().forEach { entry -> if (entry.starred) dao.hideFromRecents(entry.uri) else forget(entry) }
        }
    }

    /** Files opened through a folder granted in Browse that is being removed: Caden can't reopen them. */
    suspend fun forgetUnderFolder(treeUri: String) = withContext(Dispatchers.IO) {
        recordLock.withLock {
            dao.withUriPrefix(FolderUris.documentPrefix(treeUri)).forEach { dao.delete(it.uri) }
        }
    }

    /** Recents and Starred entries whose name contains [query], most recently opened first; updates live. */
    fun searchByName(query: String, limit: Int = SEARCH_LIMIT): Flow<List<RecentFile>> {
        val escaped = query.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        return dao.searchByName(escaped, limit)
    }

    private suspend fun forget(entry: RecentFile) {
        dao.delete(entry.uri)
        if (entry.isInboxCopy) files.deleteInboxCopy(entry.uri.toUri()) else files.releaseReadAccess(entry.uri.toUri())
        thumbnails.forget(entry.uri, entry.sizeBytes)
    }

    /** Whether [entry] can still be reopened and is the same file as [opened]. */
    private suspend fun isUsable(entry: RecentFile, opened: OpenedFile): Boolean {
        val uri = entry.uri.toUri()
        if (entry.isInboxCopy) {
            val sameSize = entry.sizeBytes == null || opened.sizeBytes == null || entry.sizeBytes == opened.sizeBytes
            return sameSize && files.inboxCopyExists(uri)
        }
        return files.hasPersistedAccess(uri) || (entry.uri == opened.uri.toString() && files.persistReadAccess(uri))
    }

    private suspend fun trimInbox(keep: String) {
        val uses = dao.inboxCopies().associate { it.uri to InboxPolicy.Use(it.lastOpenedAt, it.starred) }
        files.trimInbox(uses, keep).forEach { dao.delete(it) }
    }

    companion object {
        /** Home shows this many recent files. */
        const val RECENTS_SHOWN = 8

        /** Search shows at most this many library files. */
        const val SEARCH_LIMIT = 200
    }
}
