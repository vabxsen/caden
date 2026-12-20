package com.vabxsen.caden.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.vabxsen.caden.ui.components.FilePreviewCard
import com.vabxsen.caden.ui.theme.CadenDimens

/**
 * A Home tab's file grid, under the tabs: preview cards, two columns on a phone and more where there's room. It
 * ends with room for the Open file button. Put headings in full-width items.
 */
@Composable
fun LibraryTabGrid(state: LazyGridState, modifier: Modifier = Modifier, content: LazyGridScope.() -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(CadenDimens.GridMinCellWidth),
        state = state,
        modifier = modifier.fillMaxSize(),
        contentPadding = libraryTabPadding(),
        horizontalArrangement = Arrangement.spacedBy(CadenDimens.GridColumnGap),
        verticalArrangement = Arrangement.spacedBy(CadenDimens.GridRowGap),
        content = content,
    )
}

/** [LibraryTabGrid] for rows (the Folders tab). */
@Composable
fun LibraryTabList(state: LazyListState, modifier: Modifier = Modifier, content: LazyListScope.() -> Unit) {
    LazyColumn(state = state, modifier = modifier.fillMaxSize(), contentPadding = libraryTabPadding(), content = content)
}

@Composable
private fun libraryTabPadding(): PaddingValues {
    val navBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    return PaddingValues(
        start = CadenDimens.ScreenHorizontal,
        end = CadenDimens.ScreenHorizontal,
        top = CadenDimens.TabRowTopGap,
        bottom = navBar + CadenDimens.FabClearance,
    )
}

/** Library files as preview cards in a lazy grid: tap opens, long-press asks for the actions sheet. */
fun LazyGridScope.libraryFileCards(
    files: List<LibraryFileUi>,
    onOpen: (LibraryFileUi) -> Unit,
    onLongPress: (LibraryFileUi) -> Unit,
    withSize: Boolean = false,
) {
    items(files, key = { it.uri }, contentType = { "file" }) { file ->
        FilePreviewCard(
            name = file.name,
            detail = libraryDetail(file, withSize),
            kind = file.kind,
            progress = file.progress,
            preview = rememberThumbnail(file),
            onClick = { onOpen(file) },
            onLongClick = { onLongPress(file) },
        )
    }
}

/** How far through the file is (0..1), for a file read past its first page; an EPUB's is out of 100. */
val LibraryFileUi.progress: Float?
    get() {
        val page = progressPage ?: return null
        val count = pageCount?.takeIf { it > 0 } ?: return null
        return (page.toFloat() / count).coerceIn(0f, 1f)
    }
