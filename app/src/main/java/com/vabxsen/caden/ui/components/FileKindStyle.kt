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
        FileKind.DOCX -> colors.word
        FileKind.XLSX -> colors.excel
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
        FileKind.DOCX -> colors.onWord
        FileKind.XLSX -> colors.onExcel
        FileKind.CSV, FileKind.TXT -> colors.background
    }
}

@get:DrawableRes
val FileKind.iconRes: Int
    get() = when (this) {
        FileKind.PDF -> R.drawable.ic_file
        FileKind.DOCX -> R.drawable.ic_word
        FileKind.XLSX, FileKind.CSV -> R.drawable.ic_sheet
        FileKind.TXT -> R.drawable.ic_word
    }

/** Plural label used on Home tiles and type-list titles. */
@get:StringRes
val FileKind.tileLabelRes: Int
    get() = when (this) {
        FileKind.PDF -> R.string.tile_pdfs
        FileKind.DOCX, FileKind.TXT -> R.string.tile_word
        FileKind.XLSX, FileKind.CSV -> R.string.tile_excel
    }

/** One-line empty state for a type list. */
@get:StringRes
val FileKind.typeListEmptyRes: Int
    get() = when (this) {
        FileKind.PDF -> R.string.type_list_empty_pdf
        FileKind.DOCX, FileKind.TXT -> R.string.type_list_empty_word
        FileKind.XLSX, FileKind.CSV -> R.string.type_list_empty_excel
    }
