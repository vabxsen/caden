package com.vabxsen.caden.ui.components

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import com.vabxsen.caden.R
import com.vabxsen.caden.data.files.FileKind
import com.vabxsen.caden.ui.theme.CadenTheme

/** Type colour used for tiles, colour bars and dots. */
@Composable
@ReadOnlyComposable
fun FileKind.markerColor(): Color {
    val colors = CadenTheme.colors
    return when (this) {
        FileKind.PDF -> colors.pdf
        FileKind.DOCX, FileKind.DOC -> colors.word
        FileKind.XLSX, FileKind.XLS -> colors.excel
        FileKind.PPTX -> colors.powerpoint
        FileKind.EPUB -> colors.epub
        FileKind.CSV, FileKind.TXT -> colors.other
    }
}

/** Text and icon colour on top of [markerColor]. */
@Composable
@ReadOnlyComposable
fun FileKind.onMarkerColor(): Color {
    val colors = CadenTheme.colors
    return when (this) {
        FileKind.PDF -> colors.onPdf
        FileKind.DOCX, FileKind.DOC -> colors.onWord
        FileKind.XLSX, FileKind.XLS -> colors.onExcel
        FileKind.PPTX -> colors.onPowerpoint
        FileKind.EPUB -> colors.onEpub
        FileKind.CSV, FileKind.TXT -> colors.background
    }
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

/** One-line empty state for a type list. */
@get:StringRes
val FileKind.typeListEmptyRes: Int
    get() = when (this) {
        FileKind.PDF -> R.string.type_list_empty_pdf
        FileKind.DOCX, FileKind.DOC, FileKind.TXT, FileKind.PPTX, FileKind.EPUB -> R.string.type_list_empty_word
        FileKind.XLSX, FileKind.XLS, FileKind.CSV -> R.string.type_list_empty_excel
    }
