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

/** A file row in Recent, Starred or a type list. */
@Immutable
data class LibraryFileUi(
    val uri: String,
    val name: String,
    val kind: FileKind,
    val sizeBytes: Long?,
    val lastOpenedAt: Long,
    /** One-based page for "Page 34 of 82", once a PDF has been read past its first page. */
    val progressPage: Int?,
    val pageCount: Int?,
    val starred: Boolean,
    val inRecents: Boolean,
)

fun RecentFile.toUi(): LibraryFileUi = LibraryFileUi(
    uri = uri,
    name = displayName,
    kind = type,
    sizeBytes = sizeBytes,
    lastOpenedAt = lastOpenedAt,
    progressPage = lastPage?.takeIf { it > 0 && pageCount != null }?.plus(1),
    pageCount = pageCount,
    starred = starred,
    inRecents = inRecents,
)

/** Ways to order a type list. */
enum class LibrarySort(val comparator: Comparator<LibraryFileUi>) {
    RECENT(compareByDescending { it.lastOpenedAt }),
    NAME(compareBy<LibraryFileUi, String>(String.CASE_INSENSITIVE_ORDER) { it.name }.thenByDescending { it.lastOpenedAt }),
    SIZE(compareByDescending<LibraryFileUi> { it.sizeBytes ?: -1L }.thenByDescending { it.lastOpenedAt }),
}

/**
 * The line under a file's name: "Page 34 of 82" for a PDF with progress, otherwise when it was last
 * opened ("Yesterday"). [withSize] adds the size ("Yesterday · 2.4 MB").
 */
@Composable
fun libraryDetail(file: LibraryFileUi, withSize: Boolean = false): String {
    val context = LocalContext.current
    val now = System.currentTimeMillis()
    val main = when {
        file.progressPage != null && file.pageCount != null ->
            stringResource(R.string.recent_page_progress, file.progressPage, file.pageCount)
        now - file.lastOpenedAt < DateUtils.MINUTE_IN_MILLIS -> stringResource(R.string.time_just_now)
        else -> DateUtils.getRelativeTimeSpanString(file.lastOpenedAt, now, DateUtils.MINUTE_IN_MILLIS).toString()
    }
    val size = file.sizeBytes
    if (!withSize || size == null) return main
    return stringResource(R.string.file_detail_with_size, main, Formatter.formatShortFileSize(context, size))
}
