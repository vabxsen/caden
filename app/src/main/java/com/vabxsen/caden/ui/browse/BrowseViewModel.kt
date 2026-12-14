package com.vabxsen.caden.ui.browse

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vabxsen.caden.data.ApplicationScope
import com.vabxsen.caden.data.db.GrantedFolder
import com.vabxsen.caden.data.library.AddFolderResult
import com.vabxsen.caden.data.library.FolderRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
data class BrowseUiState(
    val folders: List<GrantedFolder> = emptyList(),
    val loaded: Boolean = false,
)

/** One-off messages for Browse's snackbar. */
enum class BrowseNotice {
    /** Android didn't let Caden keep access to the picked folder. */
    ADD_FAILED,
}

/** The folders granted in Browse: add (from the tree picker) and remove. */
@HiltViewModel
class BrowseViewModel @Inject constructor(
    private val folders: FolderRepository,
    @param:ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {

    val uiState: StateFlow<BrowseUiState> = folders.folders()
        .map { BrowseUiState(it, loaded = true) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), BrowseUiState())

    private val _notices = Channel<BrowseNotice>(Channel.BUFFERED)
    val notices: Flow<BrowseNotice> = _notices.receiveAsFlow()

    init {
        // Keeps Search and the type lists current with what changed in the folders since last time.
        folders.refreshIndex()
    }

    fun add(treeUri: Uri) {
        viewModelScope.launch {
            // In the app scope, so leaving Browse mid-way can't leave a grant without its row.
            val result = appScope.async { folders.add(treeUri) }.await()
            if (result is AddFolderResult.Failed) _notices.send(BrowseNotice.ADD_FAILED)
        }
    }

    fun remove(folder: GrantedFolder) {
        appScope.launch { folders.remove(folder.treeUri) }
    }
}
