package com.vabxsen.caden.ui.components

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.vabxsen.caden.R
import com.vabxsen.caden.data.files.FileKind

/** The short name on a preview card's badge. */
val FileKind.badgeLabel: String
    get() = when (this) {
        FileKind.PDF -> "PDF"
        FileKind.DOCX -> "DOCX"
        FileKind.DOC -> "DOC"
        FileKind.XLSX -> "XLSX"
        FileKind.XLS -> "XLS"
        FileKind.CSV -> "CSV"
        FileKind.TXT -> "TXT"
        FileKind.PPTX -> "PPTX"
        FileKind.EPUB -> "EPUB"
    }

@get:DrawableRes
val FileKind.iconRes: Int
    get() = when (this) {
        FileKind.PDF -> R.drawable.ic_file
        FileKind.DOCX, FileKind.DOC, FileKind.TXT -> R.drawable.ic_word
        FileKind.XLSX, FileKind.XLS, FileKind.CSV -> R.drawable.ic_sheet
        FileKind.PPTX -> R.drawable.ic_presentation
        FileKind.EPUB -> R.drawable.ic_book_open
    }

/** Plural label used on Home tiles and type-list titles. Only [FileKind.tileKinds] have a type list. */
@get:StringRes
val FileKind.tileLabelRes: Int
    get() = when (this) {
        FileKind.PDF -> R.string.tile_pdfs
        FileKind.DOCX, FileKind.DOC, FileKind.TXT, FileKind.PPTX, FileKind.EPUB -> R.string.tile_word
        FileKind.XLSX, FileKind.XLS, FileKind.CSV -> R.string.tile_excel
    }

/** One-line empty state for a type list that shows every file on the phone. */
@get:StringRes
val FileKind.typeListNoneRes: Int
    get() = when (this) {
        FileKind.PDF -> R.string.type_list_none_pdf
        FileKind.DOCX, FileKind.DOC, FileKind.TXT, FileKind.PPTX, FileKind.EPUB -> R.string.type_list_none_word
        FileKind.XLSX, FileKind.XLS, FileKind.CSV -> R.string.type_list_none_excel
    }

/** One-line empty state for a type list without access to the phone's files. */
@get:StringRes
val FileKind.typeListEmptyRes: Int
    get() = when (this) {
        FileKind.PDF -> R.string.type_list_empty_pdf
        FileKind.DOCX, FileKind.DOC, FileKind.TXT, FileKind.PPTX, FileKind.EPUB -> R.string.type_list_empty_word
        FileKind.XLSX, FileKind.XLS, FileKind.CSV -> R.string.type_list_empty_excel
    }
