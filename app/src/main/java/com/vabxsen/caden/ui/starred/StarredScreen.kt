package com.vabxsen.caden.ui.starred

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vabxsen.caden.R
import com.vabxsen.caden.ui.components.CadenScreen
import com.vabxsen.caden.ui.components.EmptyLine
import com.vabxsen.caden.ui.components.ScreenHeader
import com.vabxsen.caden.ui.library.FileActionsSheet
import com.vabxsen.caden.ui.library.LibraryFileList
import com.vabxsen.caden.ui.library.LibraryFileUi
import com.vabxsen.caden.ui.theme.CadenDimens

/** Starred files, most recently opened first, in the same row style as Recent. */
@Composable
fun StarredScreen(
    onOpen: (LibraryFileUi) -> Unit,
    onMessage: (String) -> Unit,
    viewModel: StarredViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<LibraryFileUi?>(null) }
    CadenScreen {
        ScreenHeader(title = stringResource(R.string.nav_starred))
        Spacer(Modifier.height(CadenDimens.SectionGap))
        when {
            !state.loaded -> Unit
            state.files.isEmpty() -> EmptyLine(stringResource(R.string.starred_empty))
            else -> LibraryFileList(files = state.files, onOpen = onOpen, onLongPress = { selected = it })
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
