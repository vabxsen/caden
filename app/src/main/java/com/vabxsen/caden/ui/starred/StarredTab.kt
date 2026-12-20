package com.vabxsen.caden.ui.starred

import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vabxsen.caden.R
import com.vabxsen.caden.ui.components.EmptyLine
import com.vabxsen.caden.ui.library.FileActionsSheet
import com.vabxsen.caden.ui.library.LibraryFileUi
import com.vabxsen.caden.ui.library.LibraryTabGrid
import com.vabxsen.caden.ui.library.libraryFileCards

/** Home's Starred tab: starred files, most recently opened first, as preview cards like Recent. */
@Composable
fun StarredTab(
    gridState: LazyGridState,
    onOpen: (LibraryFileUi) -> Unit,
    onMessage: (String) -> Unit,
    viewModel: StarredViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<LibraryFileUi?>(null) }
    LibraryTabGrid(state = gridState) {
        when {
            !state.loaded -> Unit
            state.files.isEmpty() -> item(key = "empty", span = { GridItemSpan(maxLineSpan) }, contentType = "empty") {
                EmptyLine(stringResource(R.string.starred_empty))
            }
            else -> libraryFileCards(files = state.files, onOpen = onOpen, onLongPress = { selected = it })
        }
    }
    selected?.let { file ->
        FileActionsSheet(
            file = file,
            onDismiss = { selected = null },
            onToggleStar = { viewModel.toggleStar(file) },
            onRemoveFromRecents = { viewModel.removeFromRecents(file) },
            onMessage = onMessage,
        )
    }
}
