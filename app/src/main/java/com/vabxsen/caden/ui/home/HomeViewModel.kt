package com.vabxsen.caden.ui.home

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.vabxsen.caden.data.files.FileKind
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

/** A row in the Recent section. */
@Immutable
data class RecentFileUi(
    val uri: String,
    val name: String,
    val kind: FileKind,
    /** "Page 34 of 82" for PDFs with progress, otherwise a relative time like "Yesterday". */
    val detail: String,
)

@Immutable
data class HomeUiState(
    val recents: List<RecentFileUi> = emptyList(),
)

/** Phase 1: Recent is always empty. Phase 3 feeds it from Room through LibraryRepository. */
@HiltViewModel
class HomeViewModel @Inject constructor() : ViewModel() {
    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()
}
