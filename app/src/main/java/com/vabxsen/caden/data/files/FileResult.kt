package com.vabxsen.caden.data.files

/** Why a file could not be opened. The UI maps each to a friendly message. */
sealed interface FileError {
    /** Deleted, moved, or the provider no longer knows it. */
    data object NotFound : FileError

    /** Caden's access is gone or was never given (including raw `file://` paths). */
    data object PermissionLost : FileError

    /** Truncated, half-downloaded or otherwise unreadable. */
    data object Corrupt : FileError

    /** A PDF, Word, Excel or PowerPoint file that needs a password. */
    data object PasswordProtected : FileError

    /** Not a type Caden opens (.ppt and others), or an old file it can't read (Word 6 saved fast, say). */
    data object Unsupported : FileError

    /** Too big to open here. */
    data object TooLarge : FileError

    /** The file read fine, but the viewer couldn't lay it out (the Word or Excel renderer crashed, say). */
    data object DisplayFailed : FileError

    /** Word, Excel, CSV, PowerPoint and EPUB need Android System WebView, and this device has none that works. */
    data object WebViewUnavailable : FileError
}

/** Result of a file operation: a value or a [FileError]. */
sealed interface FileResult<out T> {
    data class Success<out T>(val value: T) : FileResult<T>

    data class Failure(val error: FileError) : FileResult<Nothing>
}
