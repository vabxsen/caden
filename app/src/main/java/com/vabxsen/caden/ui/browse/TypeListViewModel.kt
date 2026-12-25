package com.vabxsen.caden.ui.browse

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.vabxsen.caden.data.files.FileKind
import com.vabxsen.caden.data.library.FolderRepository
import com.vabxsen.caden.data.library.LibraryRepository
import com.vabxsen.caden.data.library.PhoneFileRepository
import com.vabxsen.caden.ui.library.LibraryFileUi
import com.vabxsen.caden.ui.library.LibraryListViewModel
import com.vabxsen.caden.ui.library.LibrarySort
import com.vabxsen.caden.ui.library.foundFiles
import com.vabxsen.caden.ui.library.notIn
import com.vabxsen.caden.ui.library.toUi
import com.vabxsen.caden.ui.navigation.TypeListRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@Immutable
data class TypeListUiState(
    val kind: FileKind,
    val files: List<LibraryFileUi> = emptyList(),
    val sort: LibrarySort = LibrarySort.RECENT,
    /** Whether Caden may see every file on the phone. If not, the list offers to turn that on. */
    val phoneAccess: Boolean = true,
    val loaded: Boolean = false,
)

/**
 * Every file of one type: files from Recents and Starred, files in folders granted in Browse, and, with access, every
 * one on the phone. The folder and phone indexes are refreshed when the list opens or comes back.
 */
@HiltViewModel
class TypeListViewModel @Inject constructor(
    library: LibraryRepository,
    private val folders: FolderRepository,
    private val phone: PhoneFileRepository,
    private val savedState: SavedStateHandle,
) : LibraryListViewModel(library) {

    val kind: FileKind = FileKind.fromNameOrNull(savedState.toRoute<TypeListRoute>().kind) ?: FileKind.PDF

    private val sort = savedState.getStateFlow(KEY_SORT, LibrarySort.RECENT.name)

    init {
        refresh()
    }

    /** Looks for new files, and for access being turned on or off. */
    fun refresh() {
        folders.refreshIndex()
        phone.refresh()
    }

    val uiState: StateFlow<TypeListUiState> =
        combine(library.byTypes(kind.members), folders.index, phone.index, sort) { known, inFolders, onPhone, sortName ->
            val order = LibrarySort.entries.firstOrNull { it.name == sortName } ?: LibrarySort.RECENT
            // Files Caden has opened keep their library entry (star, progress); the rest are found files.
            val fromLibrary = known.map { it.toUi() }
            val found = foundFiles(
                inFolders = inFolders.files.filter { it.kind.group == kind },
                onPhone = onPhone.files.filter { it.kind.group == kind },
            ).notIn(fromLibrary).map { it.toUi() }
            TypeListUiState(
                kind = kind,
                files = (fromLibrary + found).sortedWith(order.comparator),
                sort = order,
                phoneAccess = onPhone.access,
                // Not before the phone was read once, so "No PDFs" doesn't flash first.
                loaded = !onPhone.access || onPhone.scanned,
            )
        }
            // A phone can hold thousands of files.
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), TypeListUiState(kind))

    fun setSort(order: LibrarySort) {
        savedState[KEY_SORT] = order.name
    }

    private companion object {
        const val KEY_SORT = "sort"
    }
}
