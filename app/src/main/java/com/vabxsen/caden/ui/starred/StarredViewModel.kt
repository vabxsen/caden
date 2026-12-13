package com.vabxsen.caden.ui.starred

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
data class StarredUiState(
    val files: List<LibraryFileUi> = emptyList(),
    val loaded: Boolean = false,
)

@HiltViewModel
class StarredViewModel @Inject constructor(library: LibraryRepository) : LibraryListViewModel(library) {
    val uiState: StateFlow<StarredUiState> = library.starred()
        .map { files -> StarredUiState(files = files.map { it.toUi() }, loaded = true) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), StarredUiState())
}
