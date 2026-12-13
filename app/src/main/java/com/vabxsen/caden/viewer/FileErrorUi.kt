package com.vabxsen.caden.viewer

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.vabxsen.caden.R
import com.vabxsen.caden.data.files.FileError
import com.vabxsen.caden.data.files.FileKind

/** Friendly message for each [FileError]. */
@get:StringRes
val FileError.messageRes: Int
    get() = when (this) {
        FileError.NotFound -> R.string.error_not_found
        FileError.PermissionLost -> R.string.error_permission
        FileError.Corrupt -> R.string.error_corrupt
        FileError.PasswordProtected -> R.string.error_password
        FileError.Unsupported -> R.string.error_unsupported
        FileError.TooLarge -> R.string.error_too_large
    }

@get:DrawableRes
val FileError.iconRes: Int
    get() = when (this) {
        FileError.PasswordProtected -> R.drawable.ic_lock
        FileError.Unsupported -> R.drawable.ic_file_question
        FileError.NotFound,
        FileError.PermissionLost,
        FileError.Corrupt,
        FileError.TooLarge,
        -> R.drawable.ic_file_x
    }

/** Errors where another app might still manage, so the screen offers "Open with another app". */
val FileError.offersOtherApp: Boolean
    get() = this == FileError.Corrupt || this == FileError.PasswordProtected || this == FileError.Unsupported

/** "PDF document", "Word document" and so on, for File info. */
@get:StringRes
val FileKind.typeNameRes: Int
    get() = when (this) {
        FileKind.PDF -> R.string.kind_pdf
        FileKind.DOCX -> R.string.kind_docx
        FileKind.XLSX -> R.string.kind_xlsx
        FileKind.CSV -> R.string.kind_csv
        FileKind.TXT -> R.string.kind_txt
    }
