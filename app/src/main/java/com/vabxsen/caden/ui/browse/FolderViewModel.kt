package com.vabxsen.caden.ui.browse

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.vabxsen.caden.data.files.FileError
import com.vabxsen.caden.data.files.FileResult
import com.vabxsen.caden.data.library.FolderChild
import com.vabxsen.caden.data.library.FolderRepository
import com.vabxsen.caden.data.library.LibraryRepository
import com.vabxsen.caden.ui.library.LibraryFileUi
import com.vabxsen.caden.ui.library.LibraryListViewModel
import com.vabxsen.caden.ui.library.toUi
import com.vabxsen.caden.ui.navigation.FolderRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One level of a granted folder. [error] if it can't be read (deleted, or access was taken away). */
@Immutable
data class FolderUiState(
    val name: String,
    val folders: List<FolderChild> = emptyList(),
    val files: List<LibraryFileUi> = emptyList(),
    val loaded: Boolean = false,
    val error: FileError? = null,
)

/**
 * Lists one level of a folder granted in Browse, off the main thread: subfolders first, then the files
 * Caden can open, each by name. Files already in the library show their star and progress.
 */
@HiltViewModel
class FolderViewModel @Inject constructor(
    private val folders: FolderRepository,
    library: LibraryRepository,
    savedState: SavedStateHandle,
) : LibraryListViewModel(library) {

    val route: FolderRoute = savedState.toRoute<FolderRoute>()

    private val listing = MutableStateFlow(FolderUiState(route.name))

    /** The listing, with library details (starred, progress) for files Caden has opened before. */
    val uiState: StateFlow<FolderUiState> =
        combine(listing, library.underFolder(route.treeUri)) { state, known ->
            val byUri = known.associateBy { it.uri }
            state.copy(files = state.files.map { file -> byUri[file.uri]?.toUi()?.copy(name = file.name) ?: file })
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), listing.value)

    init {
        reload()
    }

    /** Reads the folder again (on open, and when coming back to it). */
    fun reload() {
        viewModelScope.launch {
            listing.value = when (val result = folders.list(route.treeUri, route.documentId)) {
                is FileResult.Failure -> FolderUiState(route.name, loaded = true, error = result.error)
                is FileResult.Success -> FolderUiState(
                    name = route.name,
                    folders = result.value.folders,
                    files = result.value.files.map { it.toUi() },
                    loaded = true,
                )
            }
        }
    }
}
