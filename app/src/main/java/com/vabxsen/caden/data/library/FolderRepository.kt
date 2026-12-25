package com.vabxsen.caden.data.library

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.compose.runtime.Immutable
import androidx.core.net.toUri
import com.vabxsen.caden.data.ApplicationScope
import com.vabxsen.caden.data.db.GrantedFolder
import com.vabxsen.caden.data.db.GrantedFolderDao
import com.vabxsen.caden.data.files.FileError
import com.vabxsen.caden.data.files.FileKind
import com.vabxsen.caden.data.files.FileResult
import com.vabxsen.caden.data.files.TypeDetector
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException
import java.text.Collator
import javax.inject.Inject
import javax.inject.Singleton

/** A subfolder inside a granted folder. */
@Immutable
data class FolderChild(val documentId: String, val name: String)

/**
 * A file Caden can open but may not have opened yet: inside a granted folder ([uri] is a document URI under the
 * folder's tree), or anywhere on the phone ([PhoneFileRepository]; [uri] is its address in the phone's index).
 */
@Immutable
data class FolderFile(
    val uri: String,
    val name: String,
    val kind: FileKind,
    val sizeBytes: Long?,
    val lastModified: Long?,
    /** The folder it was found in, for the line under its name. Null at the top of the phone's storage. */
    val folderName: String?,
)

/** One level of a granted folder: subfolders first, then supported files, each by name. */
@Immutable
data class FolderContents(val folders: List<FolderChild>, val files: List<FolderFile>)

/** Supported files across every granted folder, for Search and the type lists. */
@Immutable
data class FolderIndex(val files: List<FolderFile> = emptyList(), val scanned: Boolean = false)

/** What happened when the user picked a folder in Browse. */
sealed interface AddFolderResult {
    data class Added(val folder: GrantedFolder) : AddFolderResult

    /** Android didn't let Caden keep access (it can't be kept for some providers). */
    data object Failed : AddFolderResult
}

/**
 * Folders added in Browse (`ACTION_OPEN_DOCUMENT_TREE`). Caden keeps persisted read access to each one,
 * lists a level at a time for Browse, and keeps an index of the supported files in all of them for Search
 * and the type lists.
 *
 * Folders are read with `DocumentsContract` child queries: one query per folder, where `DocumentFile`
 * would make one per file and property.
 */
@Singleton
class FolderRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dao: GrantedFolderDao,
    private val library: LibraryRepository,
    @param:ApplicationScope private val appScope: CoroutineScope,
) {
    private val resolver: ContentResolver get() = context.contentResolver

    private val _index = MutableStateFlow(FolderIndex())

    /** Updated by [refreshIndex]. */
    val index: StateFlow<FolderIndex> = _index.asStateFlow()

    private var scan: Job? = null
    @Volatile
    private var scannedAt = 0L

    fun folders(): Flow<List<GrantedFolder>> = dao.observeAll()

    suspend fun get(treeUri: String): GrantedFolder? = dao.get(treeUri)

    /** Keeps access to the folder the user picked and adds it to Browse. */
    suspend fun add(treeUri: Uri): AddFolderResult = withContext(Dispatchers.IO) {
        try {
            resolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            return@withContext AddFolderResult.Failed
        }
        val folder = GrantedFolder(
            treeUri = treeUri.toString(),
            displayName = rootName(treeUri) ?: treeUri.lastPathSegment?.substringAfterLast(':')?.substringAfterLast('/').orEmpty(),
            addedAt = System.currentTimeMillis(),
        )
        dao.insert(folder)
        refreshIndex(force = true)
        AddFolderResult.Added(dao.get(folder.treeUri) ?: folder)
    }

    /**
     * Removes a folder from Browse and gives up access to it. Files opened from it can't be reopened without
     * that access, so they leave Recents and Starred too.
     */
    suspend fun remove(treeUri: String) = withContext(Dispatchers.IO) {
        dao.delete(treeUri)
        library.forgetUnderFolder(treeUri)
        try {
            resolver.releasePersistableUriPermission(treeUri.toUri(), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            // Already gone.
        }
        refreshIndex(force = true)
    }

    /** One level of a granted folder. [documentId] null means the folder itself. */
    suspend fun list(treeUri: String, documentId: String?): FileResult<FolderContents> = withContext(Dispatchers.IO) {
        val tree = treeUri.toUri()
        if (!hasAccess(tree)) return@withContext FileResult.Failure(FileError.PermissionLost)
        val folderName = dao.get(treeUri)?.displayName.orEmpty()
        val parentId = documentId ?: treeDocumentId(tree) ?: return@withContext FileResult.Failure(FileError.NotFound)
        val folders = mutableListOf<FolderChild>()
        val files = mutableListOf<FolderFile>()
        val read = readChildren(tree, parentId) { child ->
            when (child) {
                is Child.Folder -> folders += FolderChild(child.documentId, child.name)
                is Child.File -> files += child.toFolderFile(tree, folderName)
            }
        }
        if (read != null) return@withContext FileResult.Failure(read)
        val collator = Collator.getInstance()
        FileResult.Success(
            FolderContents(
                folders = folders.sortedWith { a, b -> collator.compare(a.name, b.name) },
                files = files.sortedWith { a, b -> collator.compare(a.name, b.name) },
            ),
        )
    }

    /**
     * Rescans every granted folder in the background. Skipped if a scan is running or one finished in the
     * last few seconds, unless [force] (a folder was added or removed).
     */
    fun refreshIndex(force: Boolean = false) {
        synchronized(this) {
            val running = scan?.isActive == true
            val fresh = SystemClock.elapsedRealtime() - scannedAt < INDEX_FRESH_MS
            if (!force && (running || fresh)) return
            scan?.cancel()
            scan = appScope.launch(Dispatchers.IO) {
                val files = scanAll()
                _index.value = FolderIndex(files, scanned = true)
                scannedAt = SystemClock.elapsedRealtime()
            }
        }
    }

    /** Walks each granted folder breadth-first, down to [MAX_DEPTH] levels and up to [MAX_FILES] files. */
    private suspend fun scanAll(): List<FolderFile> {
        val found = mutableListOf<FolderFile>()
        var queries = 0
        for (folder in dao.all()) {
            val tree = folder.treeUri.toUri()
            if (!hasAccess(tree)) continue
            val rootId = treeDocumentId(tree) ?: continue
            var level = listOf(rootId)
            var depth = 0
            while (level.isNotEmpty() && depth <= MAX_DEPTH) {
                val next = mutableListOf<String>()
                for (parentId in level) {
                    currentCoroutineContext().ensureActive()
                    if (queries++ >= MAX_FOLDER_QUERIES || found.size >= MAX_FILES) return found
                    readChildren(tree, parentId) { child ->
                        when (child) {
                            is Child.Folder -> next += child.documentId
                            is Child.File -> if (found.size < MAX_FILES) found += child.toFolderFile(tree, folder.displayName)
                        }
                    }
                }
                level = next
                depth++
            }
        }
        return found
    }

    private sealed interface Child {
        data class Folder(val documentId: String, val name: String) : Child

        data class File(
            val documentId: String,
            val name: String,
            val kind: FileKind,
            val size: Long?,
            val lastModified: Long?,
        ) : Child
    }

    private fun Child.File.toFolderFile(tree: Uri, folderName: String) = FolderFile(
        uri = DocumentsContract.buildDocumentUriUsingTree(tree, documentId).toString(),
        name = name,
        kind = kind,
        sizeBytes = size,
        lastModified = lastModified,
        folderName = folderName,
    )

    /**
     * Reads the children of [parentId] and passes subfolders and supported files to [onChild]. Hidden
     * entries (names starting with ".") are skipped. Returns an error, or null on success.
     */
    private inline fun readChildren(tree: Uri, parentId: String, onChild: (Child) -> Unit): FileError? {
        val childrenUri = try {
            DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)
        } catch (_: IllegalArgumentException) {
            return FileError.NotFound
        }
        val cursor: Cursor = try {
            resolver.query(childrenUri, CHILD_COLUMNS, null, null, null)
        } catch (_: SecurityException) {
            return FileError.PermissionLost
        } catch (_: IllegalArgumentException) {
            return FileError.NotFound
        } catch (_: IllegalStateException) {
            return FileError.NotFound
        } catch (_: UnsupportedOperationException) {
            return FileError.NotFound
        } ?: return FileError.NotFound
        cursor.use {
            while (it.moveToNext()) {
                val id = it.getString(0) ?: continue
                val name = it.getString(1)?.takeIf { n -> n.isNotBlank() && !n.startsWith(".") } ?: continue
                val mime = it.getString(2)
                if (mime == Document.MIME_TYPE_DIR) {
                    onChild(Child.Folder(id, name))
                } else {
                    val kind = kindOf(mime, name) ?: continue
                    val size = if (it.isNull(3)) null else it.getLong(3)
                    val modified = if (it.isNull(4)) null else it.getLong(4).takeIf { time -> time > 0 }
                    onChild(Child.File(id, name, kind, size, modified))
                }
            }
        }
        return null
    }

    /** The folder's own name, as its provider reports it. */
    private fun rootName(tree: Uri): String? {
        val rootId = treeDocumentId(tree) ?: return null
        return try {
            resolver.query(
                DocumentsContract.buildDocumentUriUsingTree(tree, rootId),
                arrayOf(Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        } catch (_: SecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: FileNotFoundException) {
            null
        }
    }

    private fun hasAccess(tree: Uri): Boolean =
        resolver.persistedUriPermissions.any { it.uri == tree && it.isReadPermission }

    private fun treeDocumentId(tree: Uri): String? = try {
        DocumentsContract.getTreeDocumentId(tree)
    } catch (_: IllegalArgumentException) {
        null
    }

    private companion object {
        val CHILD_COLUMNS = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED,
        )

        /** Folders deeper than this inside a granted folder are not indexed (Browse still lists them). */
        const val MAX_DEPTH = 8
        const val MAX_FILES = 5_000
        const val MAX_FOLDER_QUERIES = 2_000

        /** A scan this recent is reused when Search or a type list opens. */
        const val INDEX_FRESH_MS = 10_000L

        /** By MIME type and extension, as when a file opens ([TypeDetector.combine]). No sniffing here. */
        fun kindOf(mime: String?, name: String): FileKind? =
            TypeDetector.combine(TypeDetector.kindForMime(mime), TypeDetector.kindForName(name))
    }
}
