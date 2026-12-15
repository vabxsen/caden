package com.vabxsen.caden.ui.browse

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.vabxsen.caden.data.files.FileKind
import com.vabxsen.caden.data.library.FolderRepository
import com.vabxsen.caden.data.library.LibraryRepository
import com.vabxsen.caden.ui.library.LibraryFileUi
import com.vabxsen.caden.ui.library.LibraryListViewModel
import com.vabxsen.caden.ui.library.LibrarySort
import com.vabxsen.caden.ui.library.notIn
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
 * Every file of one type that Caden knows: files from Recents and Starred, and files in folders granted in
 * Browse (from the folder index, which is refreshed when the list opens).
 */
@HiltViewModel
class TypeListViewModel @Inject constructor(
    library: LibraryRepository,
    folders: FolderRepository,
    private val savedState: SavedStateHandle,
) : LibraryListViewModel(library) {

    val kind: FileKind = FileKind.fromNameOrNull(savedState.toRoute<TypeListRoute>().kind) ?: FileKind.PDF

    private val sort = savedState.getStateFlow(KEY_SORT, LibrarySort.RECENT.name)

    init {
        folders.refreshIndex()
    }

    val uiState: StateFlow<TypeListUiState> =
        combine(library.byTypes(kind.members), folders.index, sort) { known, index, sortName ->
            val order = LibrarySort.entries.firstOrNull { it.name == sortName } ?: LibrarySort.RECENT
            // Files Caden has opened keep their library entry (star, progress); the rest come from the folders.
            val fromLibrary = known.map { it.toUi() }
            val fromFolders = index.files.filter { it.kind.group == kind }.notIn(fromLibrary).map { it.toUi() }
            val files = (fromLibrary + fromFolders).sortedWith(order.comparator)
            TypeListUiState(kind, files, order, loaded = true)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), TypeListUiState(kind))

    fun setSort(order: LibrarySort) {
        savedState[KEY_SORT] = order.name
    }

    private companion object {
        const val KEY_SORT = "sort"
    }
}
