package com.vabxsen.caden.ui.browse

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.vabxsen.caden.data.files.FileKind
import com.vabxsen.caden.data.library.LibraryRepository
import com.vabxsen.caden.ui.library.LibraryFileUi
import com.vabxsen.caden.ui.library.LibraryListViewModel
import com.vabxsen.caden.ui.library.LibrarySort
import com.vabxsen.caden.ui.library.toUi
import com.vabxsen.caden.ui.navigation.TypeListRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@Immutable
data class TypeListUiState(
    val kind: FileKind,
    val files: List<LibraryFileUi> = emptyList(),
    val sort: LibrarySort = LibrarySort.RECENT,
    val loaded: Boolean = false,
)

/**
 * Every file of one type that Caden knows. Phase 3: files from Recents and Starred; Phase 5 adds files
 * in folders granted in Browse.
 */
@HiltViewModel
class TypeListViewModel @Inject constructor(
    library: LibraryRepository,
    private val savedState: SavedStateHandle,
) : LibraryListViewModel(library) {

    val kind: FileKind = FileKind.fromNameOrNull(savedState.toRoute<TypeListRoute>().kind) ?: FileKind.PDF

    private val sort = savedState.getStateFlow(KEY_SORT, LibrarySort.RECENT.name)

    val uiState: StateFlow<TypeListUiState> =
        combine(library.byType(kind), sort) { files, sortName ->
            val order = LibrarySort.entries.firstOrNull { it.name == sortName } ?: LibrarySort.RECENT
            TypeListUiState(kind, files.map { it.toUi() }.sortedWith(order.comparator), order, loaded = true)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), TypeListUiState(kind))

    fun setSort(order: LibrarySort) {
        savedState[KEY_SORT] = order.name
    }

    private companion object {
        const val KEY_SORT = "sort"
    }
}
