package com.vabxsen.caden.data.files

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * A file descriptor that supports seeking (which `PdfRenderer` needs). [tempFile] is set when the
 * provider only offered a pipe and Caden had to copy the file; delete it once the descriptor is closed.
 */
class SeekableFile(val descriptor: ParcelFileDescriptor, val tempFile: File?)

/**
 * File access through `ContentResolver` only (Storage Access Framework); Caden never reads raw paths.
 * Phase 2: metadata, type detection and opening descriptors. Phase 3 adds persisted permissions and
 * inbox copies for Recents.
 */
@Singleton
class FileRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val resolver: ContentResolver get() = context.contentResolver

    /** Copies made for providers that only hand out pipes, so `PdfRenderer` can seek. */
    private val tempDir: File get() = File(context.cacheDir, "viewer")

    /**
     * Reads the name, size and MIME type and detects the kind. [mimeHint] is the type the sending app
     * put on the intent, used after the provider's own answer.
     */
    suspend fun describe(uri: Uri, mimeHint: String?): FileResult<OpenedFile> = withContext(Dispatchers.IO) {
        when (uri.scheme) {
            ContentResolver.SCHEME_CONTENT -> Unit
            // Raw paths need storage permissions Caden deliberately doesn't have.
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
}
