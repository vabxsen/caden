package com.vabxsen.caden.ui.home

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import com.vabxsen.caden.data.library.LibraryRepository
import com.vabxsen.caden.ui.library.LibraryFileUi
import com.vabxsen.caden.ui.library.LibraryListViewModel
import com.vabxsen.caden.ui.library.toUi
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@Immutable
data class HomeUiState(
    /** The last [LibraryRepository.RECENTS_SHOWN] files opened, newest first. */
    val recents: List<LibraryFileUi> = emptyList(),
    /** False until Room has answered, so the empty line doesn't flash before the list. */
    val loaded: Boolean = false,
)

@HiltViewModel
class HomeViewModel @Inject constructor(library: LibraryRepository) : LibraryListViewModel(library) {
    val uiState: StateFlow<HomeUiState> = library.recents()
        .map { files -> HomeUiState(recents = files.map { it.toUi() }, loaded = true) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), HomeUiState())

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
