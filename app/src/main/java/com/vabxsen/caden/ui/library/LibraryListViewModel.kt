package com.vabxsen.caden.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vabxsen.caden.data.library.LibraryRepository
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Star and Remove from recents, shared by every screen that lists library files. */
abstract class LibraryListViewModel(protected val library: LibraryRepository) : ViewModel() {

    fun toggleStar(file: LibraryFileUi) {
        viewModelScope.launch { withContext(NonCancellable) { library.setStarred(file.uri, !file.starred) } }
    }

    fun removeFromRecents(file: LibraryFileUi) {
        viewModelScope.launch { withContext(NonCancellable) { library.removeFromRecents(file.uri) } }
    }
}
