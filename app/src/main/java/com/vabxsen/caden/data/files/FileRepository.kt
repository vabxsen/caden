package com.vabxsen.caden.data.files

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * A file descriptor that supports seeking (which `PdfRenderer` needs). [tempFile] is set when the
 * provider only offered a pipe and Caden had to copy the file; delete it once the descriptor is closed.
 */
class SeekableFile(val descriptor: ParcelFileDescriptor, val tempFile: File?)

/** The first [length] bytes of a file, in [bytes]. [truncated] is true if the file goes on past them. */
class ReadBytes(val bytes: ByteArray, val length: Int, val truncated: Boolean)

/**
 * File access through `ContentResolver` only (Storage Access Framework); Caden never reads raw paths.
 * Also keeps files reachable for Recents: persisted read access where the sender allows it, otherwise a
 * copy in `cacheDir/inbox`, served back to Caden (and to apps it shares with) through a FileProvider.
 */
@Singleton
class FileRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val resolver: ContentResolver get() = context.contentResolver

    /** Copies made for providers that only hand out pipes, so `PdfRenderer` can seek. */
    private val tempDir: File get() = File(context.cacheDir, "viewer")

    /** Copies of files Caden could only borrow, so Recents can reopen them. */
    private val inboxDir: File get() = File(context.cacheDir, INBOX_DIR)

    private val inboxAuthority: String get() = "${context.packageName}.files"

    /**
     * Reads the name, size and MIME type and detects the kind. [mimeHint] is the type the sending app
     * put on the intent, used after the provider's own answer.
     */
    suspend fun describe(uri: Uri, mimeHint: String?): FileResult<OpenedFile> = withContext(Dispatchers.IO) {
        when (uri.scheme) {
            ContentResolver.SCHEME_CONTENT -> Unit
            // Caden reads files through content providers only, never raw paths.
            ContentResolver.SCHEME_FILE -> return@withContext FileResult.Failure(FileError.PermissionLost)
            else -> return@withContext FileResult.Failure(FileError.Unsupported)
        }

        var displayName: String? = null
        var size: Long? = null
        try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameColumn = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeColumn = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameColumn >= 0 && !cursor.isNull(nameColumn)) displayName = cursor.getString(nameColumn)
                        if (sizeColumn >= 0 && !cursor.isNull(sizeColumn)) size = cursor.getLong(sizeColumn)
                    }
                }
        } catch (_: SecurityException) {
            return@withContext FileResult.Failure(FileError.PermissionLost)
        } catch (_: IllegalArgumentException) {
            // Some providers reject the projection; the name falls back to the URI below.
        } catch (_: UnsupportedOperationException) {
            // Same: no metadata, carry on.
        }

        val providerType = try {
            resolver.getType(uri)
        } catch (_: SecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }

        val name = displayName?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment?.substringAfterLast('/')
        var openError: FileError? = null
        val kind = TypeDetector.detect(
            mimeTypes = listOf(providerType, mimeHint),
            displayName = name,
            openStream = {
                try {
                    resolver.openInputStream(uri)
                } catch (_: FileNotFoundException) {
                    openError = FileError.NotFound
                    null
                } catch (_: SecurityException) {
                    openError = FileError.PermissionLost
                    null
                } catch (_: IllegalArgumentException) {
                    openError = FileError.NotFound
                    null
                }
            },
        )
        openError?.let { return@withContext FileResult.Failure(it) }

        FileResult.Success(
            OpenedFile(
                uri = uri,
                displayName = name.orEmpty(),
                sizeBytes = size?.takeIf { it >= 0 },
                mimeType = providerType ?: mimeHint,
                kind = kind,
            ),
        )
    }

    /**
     * Opens [uri] read-only as a seekable descriptor. If the provider returns a pipe, the file is copied
     * into the cache first.
     */
    suspend fun openSeekable(uri: Uri): FileResult<SeekableFile> = withContext(Dispatchers.IO) {
        val descriptor = try {
            resolver.openFileDescriptor(uri, "r")
        } catch (_: FileNotFoundException) {
            null
        } catch (_: SecurityException) {
            return@withContext FileResult.Failure(FileError.PermissionLost)
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: IllegalStateException) {
            null
        } ?: return@withContext FileResult.Failure(FileError.NotFound)

        if (descriptor.isSeekable()) return@withContext FileResult.Success(SeekableFile(descriptor, null))

        try {
            FileResult.Success(copyToTemp(descriptor))
        } catch (_: IOException) {
            FileResult.Failure(FileError.Corrupt)
        }
    }

    /**
     * Opens [uri], a new file the user just named in the system's save screen, for writing from the start.
     * Read-write first ("rwt"), which some writers need, then write-only for providers that offer only that.
     */
    suspend fun openForWrite(uri: Uri): FileResult<ParcelFileDescriptor> = withContext(Dispatchers.IO) {
        for (mode in WRITE_MODES) {
            val descriptor = try {
                resolver.openFileDescriptor(uri, mode)
            } catch (_: SecurityException) {
                return@withContext FileResult.Failure(FileError.PermissionLost)
            } catch (_: FileNotFoundException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            } catch (_: IllegalStateException) {
                null
            } catch (_: UnsupportedOperationException) {
                null
            }
            if (descriptor != null) return@withContext FileResult.Success(descriptor)
        }
        FileResult.Failure(FileError.NotFound)
    }

    /** Deletes [uri], a file Caden just created that couldn't be written, so no empty file is left behind. */
    suspend fun deleteCreated(uri: Uri) = withContext(Dispatchers.IO) {
        try {
            DocumentsContract.deleteDocument(resolver, uri)
        } catch (_: FileNotFoundException) {
            // Already gone.
        } catch (_: SecurityException) {
            // Not Caden's to delete after all; it stays, empty.
        } catch (_: IllegalArgumentException) {
            // Not a document URI.
        } catch (_: UnsupportedOperationException) {
            // The provider can't delete.
        }
    }

    /**
     * Maps [uri] read-only into memory, for old Office files, which are read in pieces from all over the file.
     * Nothing is loaded until it is read, so large files cost no memory. The mapping stays valid after the
     * descriptor is closed. Fails with [FileError.TooLarge] past [maxBytes].
     */
    suspend fun map(uri: Uri, maxBytes: Long): FileResult<ByteBuffer> = withContext(Dispatchers.IO) {
        when (val opened = openSeekable(uri)) {
            is FileResult.Failure -> opened
            is FileResult.Success -> {
                val file = opened.value
                try {
                    FileInputStream(file.descriptor.fileDescriptor).channel.use { channel ->
                        val size = channel.size()
                        if (size > maxBytes) {
                            FileResult.Failure(FileError.TooLarge)
                        } else {
                            FileResult.Success(channel.map(FileChannel.MapMode.READ_ONLY, 0, size))
                        }
                    }
                } catch (_: IOException) {
                    FileResult.Failure(FileError.Corrupt)
                } finally {
                    file.descriptor.close()
                    file.tempFile?.delete()
                }
            }
        }
    }

    /**
     * Opens [uri] as a stream. Blocking: the Word and Excel viewer calls it from the WebView's own
     * loader thread, which can't suspend.
     */
    fun openStreamBlocking(uri: Uri): FileResult<InputStream> = try {
        resolver.openInputStream(uri)?.let { FileResult.Success(it) } ?: FileResult.Failure(FileError.NotFound)
    } catch (_: FileNotFoundException) {
        FileResult.Failure(FileError.NotFound)
    } catch (_: SecurityException) {
        FileResult.Failure(FileError.PermissionLost)
    } catch (_: IllegalArgumentException) {
        FileResult.Failure(FileError.NotFound)
    } catch (_: IllegalStateException) {
        FileResult.Failure(FileError.NotFound)
    }

    /**
     * Reads up to [maxBytes] of [uri] for the text viewer. [ReadBytes.truncated] is true when the file is
     * longer than that.
     */
    suspend fun readStart(uri: Uri, maxBytes: Int): FileResult<ReadBytes> = withContext(Dispatchers.IO) {
        when (val opened = openStreamBlocking(uri)) {
            is FileResult.Failure -> opened
            is FileResult.Success -> try {
                opened.value.use { input ->
                    // Grows as it reads, so a small file costs a small buffer. One byte past the limit
                    // tells a file of exactly maxBytes from a longer one.
                    val output = ByteArrayOutputStream(READ_CHUNK)
                    val chunk = ByteArray(READ_CHUNK)
                    val limit = maxBytes + 1
                    while (output.size() < limit) {
                        val n = input.read(chunk, 0, minOf(chunk.size, limit - output.size()))
                        if (n < 0) break
                        output.write(chunk, 0, n)
                    }
                    val bytes = output.toByteArray()
                    val truncated = bytes.size > maxBytes
                    FileResult.Success(ReadBytes(bytes, length = minOf(bytes.size, maxBytes), truncated = truncated))
                }
            } catch (_: IOException) {
                FileResult.Failure(FileError.Corrupt)
            }
        }
    }

    private fun ParcelFileDescriptor.isSeekable(): Boolean = try {
        Os.lseek(fileDescriptor, 0, OsConstants.SEEK_CUR)
        true
    } catch (_: ErrnoException) {
        false
    }

    private fun copyToTemp(pipe: ParcelFileDescriptor): SeekableFile {
        val dir = tempDir
        dir.mkdirs()
        deleteStaleTemps(dir)
        val file = File.createTempFile("open", ".tmp", dir)
        try {
            ParcelFileDescriptor.AutoCloseInputStream(pipe).use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            }
            return SeekableFile(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY), file)
        } catch (e: IOException) {
            file.delete()
            throw e
        }
    }

    /** Copies are deleted when their viewer closes; this catches ones left behind by a killed process. */
    private fun deleteStaleTemps(dir: File) {
        val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1)
        dir.listFiles()?.forEach { if (it.lastModified() < cutoff) it.delete() }
    }

    /** Tries to keep read access to [uri] across restarts. True if Caden has it now. */
    suspend fun persistReadAccess(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT || isInboxUri(uri)) return@withContext false
        if (hasPersistedAccess(uri)) return@withContext true
        try {
            // Works for picker results; most "Open with" and "Share" senders don't allow it.
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    /**
     * True if Caden kept access to [uri] itself, or to a folder (granted in Browse) that [uri] was opened from, or if
     * it is one of the phone's files and the user lets Caden see them all ([StorageAccess]).
     */
    suspend fun hasPersistedAccess(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        if (StorageAccess.isPhoneFile(uri) && StorageAccess.isGranted(context)) return@withContext true
        val tree = FolderUris.treeOf(uri)
        resolver.persistedUriPermissions.any { it.isReadPermission && (it.uri == uri || (tree != null && it.uri == tree)) }
    }

    suspend fun releaseReadAccess(uri: Uri) = withContext(Dispatchers.IO) {
        try {
            resolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            // Not held (anymore): nothing to release.
        }
    }

    /** True for URIs of Caden's own inbox copies. */
    fun isInboxUri(uri: Uri): Boolean =
        uri.scheme == ContentResolver.SCHEME_CONTENT && uri.authority == inboxAuthority

    suspend fun inboxCopyExists(uri: Uri): Boolean = withContext(Dispatchers.IO) { inboxFile(uri)?.isFile == true }

    /**
     * Copies [uri] to `cacheDir/inbox/<key>/<name>` and returns the copy's URI. The key is a hash of the URI
     * and size, so opening the same file again reuses its copy. Files over [InboxPolicy.MAX_COPY_BYTES]
     * fail with [FileError.TooLarge], also when the size was unknown and turns up while copying.
     */
    suspend fun copyToInbox(uri: Uri, displayName: String, sizeBytes: Long?, kind: FileKind): FileResult<Uri> =
        withContext(Dispatchers.IO) {
            if (sizeBytes != null && sizeBytes > InboxPolicy.MAX_COPY_BYTES) {
                return@withContext FileResult.Failure(FileError.TooLarge)
            }
            val dir = File(inboxDir, inboxKey(uri, sizeBytes))
            val target = File(dir, InboxPolicy.safeFileName(displayName, kind.extensions.first()))
            if (target.isFile && (sizeBytes == null || target.length() == sizeBytes)) {
                target.setLastModified(System.currentTimeMillis())
                return@withContext FileResult.Success(inboxUriFor(target))
            }
            dir.deleteRecursively()
            dir.mkdirs()
            val partial = File(dir, target.name + PART_SUFFIX)
            val error: FileError? = try {
                val input = resolver.openInputStream(uri)
                if (input == null) {
                    FileError.NotFound
                } else {
                    val fits = input.use { copyAtMost(it, partial, InboxPolicy.MAX_COPY_BYTES) }
                    when {
                        !fits -> FileError.TooLarge
                        !partial.renameTo(target) -> FileError.Corrupt
                        else -> null
                    }
                }
            } catch (_: FileNotFoundException) {
                FileError.NotFound
            } catch (_: SecurityException) {
                FileError.PermissionLost
            } catch (_: IllegalArgumentException) {
                FileError.NotFound
            } catch (_: IOException) {
                FileError.Corrupt
            }
            if (error != null) {
                dir.deleteRecursively()
                FileResult.Failure(error)
            } else {
                FileResult.Success(inboxUriFor(target))
            }
        }

    /** Marks an inbox copy as just used. */
    suspend fun touchInboxCopy(uri: Uri) = withContext(Dispatchers.IO) {
        inboxFile(uri)?.setLastModified(System.currentTimeMillis())
    }

    suspend fun deleteInboxCopy(uri: Uri) = withContext(Dispatchers.IO) {
        inboxFile(uri)?.parentFile?.deleteRecursively()
    }

    /**
     * Keeps the inbox under [InboxPolicy.CAP_BYTES]: deletes copies no Recents entry uses (left by a crash),
     * then the oldest ones, unstarred first. [uses] maps each copy's URI to its Recents entry. Never touches
     * [keep]. Returns the URIs of deleted copies that had an entry, so their entries can go too.
     */
    suspend fun trimInbox(uses: Map<String, InboxPolicy.Use>, keep: String): List<String> =
        withContext(Dispatchers.IO) {
            val dirs = inboxDir.listFiles()?.filter { it.isDirectory } ?: return@withContext emptyList()
            val entries = mutableListOf<InboxPolicy.Entry>()
            for (dir in dirs) {
                val file = dir.listFiles()?.firstOrNull { it.isFile && !it.name.endsWith(PART_SUFFIX) }
                val uri = file?.let { inboxUriFor(it).toString() }
                val use = uri?.let { uses[it] }
                if (use == null) {
                    if (uri != keep) dir.deleteRecursively()
                    continue
                }
                val bytes = dir.walkBottomUp().filter { it.isFile }.sumOf { it.length() }
                entries += InboxPolicy.Entry(uri, bytes, use.lastOpenedAt, use.starred)
            }
            val evicted = InboxPolicy.evictions(entries, keep = setOf(keep))
            evicted.forEach { inboxFile(it.toUri())?.parentFile?.deleteRecursively() }
            evicted
        }

    /** The file behind an inbox URI, or null if [uri] isn't one or points outside the inbox. */
    private fun inboxFile(uri: Uri): File? {
        if (!isInboxUri(uri)) return null
        val segments = uri.pathSegments
        if (segments.size != 3 || segments[0] != INBOX_DIR) return null
        val root = inboxDir.canonicalFile
        val file = File(File(root, segments[1]), segments[2]).canonicalFile
        return file.takeIf { it.parentFile?.parentFile == root }
    }

    private fun inboxUriFor(file: File): Uri = FileProvider.getUriForFile(context, inboxAuthority, file)

    private fun inboxKey(uri: Uri, sizeBytes: Long?): String {
        val digest = MessageDigest.getInstance("SHA-256").digest("$uri|${sizeBytes ?: -1}".toByteArray())
        return digest.take(INBOX_KEY_BYTES).joinToString("") { "%02x".format(it) }
    }

    /** Copies [input] to [target]. Returns false (and stops) once more than [limit] bytes arrive. */
    private fun copyAtMost(input: InputStream, target: File, limit: Long): Boolean {
        var total = 0L
        val buffer = ByteArray(COPY_BUFFER_BYTES)
        target.outputStream().use { output ->
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > limit) return false
                output.write(buffer, 0, read)
            }
        }
        return true
    }

    private companion object {
        /** How a new file is opened for writing, in order of preference (see [openForWrite]). */
        val WRITE_MODES = listOf("rwt", "w")

        const val INBOX_DIR = "inbox"
        const val PART_SUFFIX = ".part"
        const val INBOX_KEY_BYTES = 8
        const val COPY_BUFFER_BYTES = 64 * 1024
        const val READ_CHUNK = 64 * 1024
    }
}
