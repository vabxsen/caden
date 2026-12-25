package com.vabxsen.caden.ui.search

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.vabxsen.caden.data.files.FileKind
import com.vabxsen.caden.data.library.FolderFile
import com.vabxsen.caden.data.library.FolderRepository
import com.vabxsen.caden.data.library.LibraryRepository
import com.vabxsen.caden.data.library.PhoneFileRepository
import com.vabxsen.caden.ui.library.LibraryFileUi
import com.vabxsen.caden.ui.library.LibraryListViewModel
import com.vabxsen.caden.ui.library.foundFiles
import com.vabxsen.caden.ui.library.notIn
import com.vabxsen.caden.ui.library.toUi
import com.vabxsen.caden.ui.theme.CadenMotion
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import javax.inject.Inject

/** Results for one type, under its heading. */
@Immutable
data class SearchGroup(val kind: FileKind, val files: List<LibraryFileUi>)

/** [searched] is the query the results are for (empty until the first search). */
@Immutable
data class SearchUiState(
    val searched: String = "",
    val groups: List<SearchGroup> = emptyList(),
    /** The phone or folders are still being read for the first time; more results may appear. */
    val indexing: Boolean = false,
    /** Whether Caden may see every file on the phone. If not, Search offers to turn that on. */
    val phoneAccess: Boolean = true,
) {
    val empty: Boolean get() = groups.isEmpty()
}

/**
 * Searches file names in Recents, Starred, the granted folders and, with access, the whole phone as the user types
 * (250 ms after the last key). Results are grouped by type, in the order of the Home tiles.
 */
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    library: LibraryRepository,
    private val folders: FolderRepository,
    private val phone: PhoneFileRepository,
    private val savedState: SavedStateHandle,
) : LibraryListViewModel(library) {

    private val query = savedState.getStateFlow(KEY_QUERY, "")

    init {
        refresh()
    }

    /** Looks for new files, and for access being turned on or off. */
    fun refresh() {
        folders.refreshIndex()
        phone.refresh()
    }

    private val known = query
        .map { it.trim() }
        .debounce { if (it.isEmpty()) 0L else CadenMotion.SEARCH_DEBOUNCE_MS }
        .distinctUntilChanged()
        // Live: starring a result or opening one updates the list too.
        .flatMapLatest { text ->
            if (text.isEmpty()) {
                flowOf(text to emptyList<LibraryFileUi>())
            } else {
                library.searchByName(text).map { found -> text to found.map { it.toUi() } }
            }
        }

    val uiState: StateFlow<SearchUiState> =
        combine(known, folders.index, phone.index) { (text, fromLibrary), inFolders, onPhone ->
            val indexing = !inFolders.scanned || (onPhone.access && !onPhone.scanned)
            if (text.isEmpty()) return@combine SearchUiState(indexing = indexing, phoneAccess = onPhone.access)
            val found = foundFiles(
                inFolders = inFolders.files.filter { it.matches(text) },
                onPhone = onPhone.files.filter { it.matches(text) },
            ).notIn(fromLibrary).map { it.toUi() }
            val all = fromLibrary + found
            SearchUiState(
                searched = text,
                // Old Word and Excel files sit with the new ones.
                groups = FileKind.entries.filter { it.group == it }.mapNotNull { kind ->
                    all.filter { it.kind.group == kind }.takeIf { it.isNotEmpty() }?.let { SearchGroup(kind, it) }
                },
                indexing = indexing,
                phoneAccess = onPhone.access,
            )
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), SearchUiState())

    /** The query to put back in the field (after rotation or process death). */
    val initialQuery: String get() = query.value

    fun onQueryChanged(text: String) {
        savedState[KEY_QUERY] = text
    }

    private fun FolderFile.matches(text: String): Boolean = name.contains(text, ignoreCase = true)

    private companion object {
        const val KEY_QUERY = "query"
    }
}
