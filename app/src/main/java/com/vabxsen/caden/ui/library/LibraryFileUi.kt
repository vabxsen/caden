package com.vabxsen.caden.ui.library

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.vabxsen.caden.R
import com.vabxsen.caden.data.db.RecentFile
import com.vabxsen.caden.data.files.FileKind
import com.vabxsen.caden.data.library.FolderFile

/** A file row in Recent, Starred or a type list. */
@Immutable
data class LibraryFileUi(
    val uri: String,
    val name: String,
    val kind: FileKind,
    val sizeBytes: Long?,
    val lastOpenedAt: Long,
    /**
     * One-based page for "Page 34 of 82" (or "Slide 3 of 12"), once a file has been read past its first page.
     * For an EPUB, how far through it is, for "45% read".
     */
    val progressPage: Int?,
    val pageCount: Int?,
    val starred: Boolean,
    val inRecents: Boolean,
    /** False for a file found in a folder or on the phone that Caden hasn't opened yet (it can't be starred). */
    val inLibrary: Boolean = true,
    /** The folder a not-yet-opened file was found in; shown under its name. */
    val folderName: String? = null,
)

fun RecentFile.toUi(): LibraryFileUi = LibraryFileUi(
    uri = uri,
    name = displayName,
    kind = type,
    sizeBytes = sizeBytes,
    lastOpenedAt = lastOpenedAt,
    progressPage = lastPage?.takeIf { it > 0 && pageCount != null }?.let { if (type == FileKind.EPUB) it else it + 1 },
    pageCount = pageCount,
    starred = starred,
    inRecents = inRecents,
)

/** A file found in a folder or on the phone, for Search and the type lists. Sorted by "recent" as of its last change. */
fun FolderFile.toUi(): LibraryFileUi = LibraryFileUi(
    uri = uri,
    name = name,
    kind = kind,
    sizeBytes = sizeBytes,
    lastOpenedAt = lastModified ?: 0L,
    progressPage = null,
    pageCount = null,
    starred = false,
    inRecents = false,
    inLibrary = false,
    folderName = folderName,
)

/** Ways to order a type list. */
enum class LibrarySort(val comparator: Comparator<LibraryFileUi>) {
    RECENT(compareByDescending { it.lastOpenedAt }),
    NAME(compareBy<LibraryFileUi, String>(String.CASE_INSENSITIVE_ORDER) { it.name }.thenByDescending { it.lastOpenedAt }),
    SIZE(compareByDescending<LibraryFileUi> { it.sizeBytes ?: -1L }.thenByDescending { it.lastOpenedAt }),
}

/**
 * The line under a file's name: the folder it was found in (a granted-folder file not opened yet),
 * "Page 34 of 82" for a file with progress ("Slide 3 of 12", "45% read"), otherwise when it was last opened ("Yesterday"), or changed
 * for a folder file. [withSize] adds the size ("Yesterday · 2.4 MB").
 */
@Composable
fun libraryDetail(file: LibraryFileUi, withSize: Boolean = false): String {
    val context = LocalContext.current
    val now = System.currentTimeMillis()
    val main = when {
        file.folderName != null -> file.folderName
        // A folder file whose provider gave no date: the size alone.
        file.lastOpenedAt <= 0L -> null
        file.progressPage != null && file.pageCount != null -> when (file.kind) {
            FileKind.EPUB -> stringResource(R.string.recent_book_progress, file.progressPage)
            FileKind.PPTX -> stringResource(R.string.recent_slide_progress, file.progressPage, file.pageCount)
            else -> stringResource(R.string.recent_page_progress, file.progressPage, file.pageCount)
        }
        now - file.lastOpenedAt < DateUtils.MINUTE_IN_MILLIS -> stringResource(R.string.time_just_now)
        else -> DateUtils.getRelativeTimeSpanString(file.lastOpenedAt, now, DateUtils.MINUTE_IN_MILLIS).toString()
    }
    val size = file.sizeBytes
    if (main == null) return size?.let { Formatter.formatShortFileSize(context, it) }.orEmpty()
    if (!withSize || size == null) return main
    return stringResource(R.string.file_detail_with_size, main, Formatter.formatShortFileSize(context, size))
}

/**
 * Files found in granted folders and on the phone, each once. A file in both keeps its folder address, the one
 * the Folders tab opens it by.
 */
fun foundFiles(inFolders: List<FolderFile>, onPhone: List<FolderFile>): List<FolderFile> =
    if (inFolders.isEmpty()) onPhone else inFolders + onPhone.notIn(inFolders.map { it.toUi() })

/**
 * Found files that aren't already in [known]. A file Caden opened another way (Open with, the
 * picker) has a different address from the same file in a folder, so a file with the same name and size as
 * a library entry counts as that entry.
 */
fun List<FolderFile>.notIn(known: List<LibraryFileUi>): List<FolderFile> {
    val uris = known.mapTo(HashSet()) { it.uri }
    val sameFile = known.mapNotNullTo(HashSet()) { file -> file.sizeBytes?.let { file.name.lowercase() to it } }
    return filter { file ->
        file.uri !in uris && (file.sizeBytes == null || (file.name.lowercase() to file.sizeBytes) !in sameFile)
    }
}
