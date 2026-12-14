package com.vabxsen.caden.ui.browse

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vabxsen.caden.R
import com.vabxsen.caden.data.files.FileError
import com.vabxsen.caden.data.library.FolderChild
import com.vabxsen.caden.ui.components.CadenListScreen
import com.vabxsen.caden.ui.components.EmptyLine
import com.vabxsen.caden.ui.components.FileRow
import com.vabxsen.caden.ui.components.FolderRow
import com.vabxsen.caden.ui.components.ScreenHeader
import com.vabxsen.caden.ui.components.markerColor
import com.vabxsen.caden.ui.library.FileActionsSheet
import com.vabxsen.caden.ui.library.LibraryFileUi
import com.vabxsen.caden.ui.library.libraryDetail
import com.vabxsen.caden.ui.theme.CadenDimens

/** One level of a granted folder: subfolders, then the files Caden can open. */
@Composable
fun FolderScreen(
    onBack: () -> Unit,
    onOpenFolder: (FolderChild) -> Unit,
    onOpen: (LibraryFileUi) -> Unit,
    onMessage: (String) -> Unit,
    viewModel: FolderViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<LibraryFileUi?>(null) }
    // Files may have been added or deleted while Caden was away.
    var resumedBefore by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (resumedBefore) viewModel.reload()
        resumedBefore = true
    }

    CadenListScreen {
        item(key = "header", contentType = "header") {
            ScreenHeader(title = state.name, onBack = onBack)
            Spacer(Modifier.height(CadenDimens.SectionGap))
        }
        val error = state.error
        when {
            !state.loaded -> Unit
            error != null -> item(key = "error", contentType = "empty") {
                EmptyLine(
                    stringResource(
                        if (error == FileError.PermissionLost) R.string.folder_access_lost else R.string.folder_unavailable,
                    ),
                )
            }
            state.folders.isEmpty() && state.files.isEmpty() -> item(key = "empty", contentType = "empty") {
                EmptyLine(stringResource(R.string.folder_empty))
            }
        }
        items(state.folders, key = { "d:" + it.documentId }, contentType = { "folder" }) { folder ->
            Box(Modifier.padding(bottom = CadenDimens.RowGap)) {
                FolderRow(name = folder.name, detail = null, onClick = { onOpenFolder(folder) })
            }
        }
        items(state.files, key = { "f:" + it.uri }, contentType = { "file" }) { file ->
            Box(Modifier.padding(bottom = CadenDimens.RowGap)) {
                FileRow(
                    name = file.name,
                    detail = folderFileDetail(file),
                    markerColor = file.kind.markerColor(),
                    onClick = { onOpen(file) },
                    onLongClick = { selected = file },
                )
            }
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

/** Inside its own folder a file doesn't need the folder's name: its progress, else its size. */
@Composable
private fun folderFileDetail(file: LibraryFileUi): String = if (file.inLibrary) {
    libraryDetail(file, withSize = true)
} else {
    libraryDetail(file.copy(folderName = null), withSize = true)
}
