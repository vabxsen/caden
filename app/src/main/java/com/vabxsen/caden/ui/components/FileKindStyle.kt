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

/** A Home type tile's fill: the bright type colour, the same in both themes. */
@Composable
@ReadOnlyComposable
fun FileKind.tileColor(): Color {
    val tiles = CadenTheme.colors.tiles
    return when (this) {
        FileKind.PDF -> tiles.pdf
        FileKind.DOCX, FileKind.DOC -> tiles.word
        FileKind.XLSX, FileKind.XLS -> tiles.excel
        FileKind.PPTX -> tiles.powerpoint
        FileKind.EPUB -> tiles.epub
        FileKind.CSV, FileKind.TXT -> tiles.other
    }
}

/** Text and icon colour on top of [tileColor]. */
@Composable
@ReadOnlyComposable
fun FileKind.onTileColor(): Color {
    val tiles = CadenTheme.colors.tiles
    return when (this) {
        FileKind.PDF -> tiles.onPdf
        FileKind.DOCX, FileKind.DOC -> tiles.onWord
        FileKind.XLSX, FileKind.XLS -> tiles.onExcel
        FileKind.PPTX -> tiles.onPowerpoint
        FileKind.EPUB -> tiles.onEpub
        FileKind.CSV, FileKind.TXT -> tiles.background
    }
}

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
