package com.vabxsen.caden.viewer

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vabxsen.caden.data.ApplicationScope
import com.vabxsen.caden.data.files.FileError
import com.vabxsen.caden.data.files.FileKind
import com.vabxsen.caden.data.files.FileRepository
import com.vabxsen.caden.data.files.FileResult
import com.vabxsen.caden.data.files.OpenedFile
import com.vabxsen.caden.data.library.LibraryRepository
import com.vabxsen.caden.data.library.RecordResult
import com.vabxsen.caden.viewer.pdf.PageSize
import com.vabxsen.caden.viewer.pdf.PdfDocumentRenderer
import com.vabxsen.caden.viewer.pdf.PdfPageLoader
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** What the viewer shows. */
sealed interface ViewerContent {
    data object Loading : ViewerContent

    /** A PDF ready to scroll. */
    @Immutable
    data class Pdf(
        val loader: PdfPageLoader,
        val pageSizes: List<PageSize>,
    ) : ViewerContent

    /** Word, Excel, CSV or text: their viewers arrive in Phase 4. */
    data class NotYet(val kind: FileKind) : ViewerContent

    data class Failed(val error: FileError) : ViewerContent
}

/** Where the reader is: the first page on screen and how far into it the screen starts (0 to 1). */
@Immutable
data class ReadingPosition(val page: Int, val offsetFraction: Float)

/** One-off messages for the viewer's snackbar. */
enum class ViewerNotice {
    /** Borrowed from another app and over 300 MB: opened, but not kept in Recents. */
    TOO_LARGE_FOR_RECENTS,
}

@Immutable
data class ViewerUiState(
    /** Null until the file's name and type are known (or if it can't be read at all). */
    val file: OpenedFile? = null,
    val content: ViewerContent = ViewerContent.Loading,
    /** The file's entry in Caden's library once it has one; the star and reading progress use it. */
    val libraryUri: String? = null,
    val starred: Boolean = false,
    /** Name from the library, for a file that can no longer be read. */
    val libraryName: String? = null,
    /** Opened from Recents, Starred or a type list, but the file is gone or access was lost. */
    val missingFromLibrary: Boolean = false,
) {
    val title: String? get() = file?.displayName?.takeIf { it.isNotBlank() } ?: libraryName
}

/**
 * Opens one file for [ViewerActivity]. The open document and its bitmap cache live here, so rotation
 * and split-screen resizes keep them (no reload flash). The reading position is kept in
 * [SavedStateHandle], so it also survives process death. It is stored as a page plus a fraction of
 * that page, so it lands on the same spot when the page width changes.
 *
 * Once a file opens it goes into Recents, and its page is saved to Room 500 ms after it stops changing
 * and when the viewer stops, so reopening it later returns to that page.
 */
@OptIn(FlowPreview::class)
@HiltViewModel
class ViewerViewModel @Inject constructor(
    private val files: FileRepository,
    private val library: LibraryRepository,
    @param:ApplicationScope private val appScope: CoroutineScope,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ViewerUiState())
    val uiState: StateFlow<ViewerUiState> = _uiState.asStateFlow()

    private val _notices = Channel<ViewerNotice>(Channel.BUFFERED)
    val notices: Flow<ViewerNotice> = _notices.receiveAsFlow()

    private val currentPage = MutableStateFlow<Int?>(null)
    private val libraryUri = MutableStateFlow<String?>(null)

    private var started = false
    private var cleared = false
    private var loader: PdfPageLoader? = null

    init {
        viewModelScope.launch {
            combine(libraryUri.filterNotNull(), currentPage.filterNotNull()) { uri, page -> uri to page }
                .debounce(PROGRESS_SAVE_DELAY_MS)
                .collect { (uri, page) -> library.saveProgress(uri, page) }
        }
    }

    /** Opens [target]. Later calls (after rotation) are ignored. */
    fun open(target: ViewerTarget) {
        if (started) return
        started = true
        val uri = target.uri
        if (uri == null) {
            _uiState.value = ViewerUiState(content = ViewerContent.Failed(FileError.NotFound))
            return
        }
        // A recreated activity for the same file keeps its spot; a newly opened file starts at its saved page.
        val freshOpen = savedState.get<String>(KEY_URI) != uri.toString()
        if (freshOpen) {
            savedState[KEY_URI] = uri.toString()
            savedState[KEY_PAGE] = 0
            savedState.remove<Int>(KEY_TOP_PAGE)
            savedState.remove<Float>(KEY_TOP_FRACTION)
        }
        viewModelScope.launch {
            when (val described = files.describe(uri, target.mimeHint)) {
                is FileResult.Failure -> showFailure(uri.toString(), described.error)
                is FileResult.Success -> {
                    val file = described.value
                    _uiState.update { it.copy(file = file) }
                    if (freshOpen) library.find(file)?.lastPage?.let { savedState[KEY_PAGE] = it }
                    when (val content = contentFor(file)) {
                        ViewerContent.Loading -> Unit
                        is ViewerContent.Failed -> showFailure(uri.toString(), content.error)
                        else -> {
                            _uiState.update { it.copy(content = content) }
                            record(file, pageCount = (content as? ViewerContent.Pdf)?.pageSizes?.size)
                        }
                    }
                }
            }
        }
    }

    /** The page under the middle of the screen changed. */
    fun onPageChanged(page: Int) {
        savedState[KEY_PAGE] = page
        currentPage.value = page
    }

    /** The scroll position changed; kept so a recreated screen opens at the same spot. */
    fun onPositionChanged(position: ReadingPosition) {
        savedState[KEY_TOP_PAGE] = position.page
        savedState[KEY_TOP_FRACTION] = position.offsetFraction
    }

    /** Where to start the list: the saved scroll position, else the top of the current page. */
    fun readingPosition(): ReadingPosition {
        val top = savedState.get<Int>(KEY_TOP_PAGE)
        return if (top != null) {
            ReadingPosition(top, savedState.get<Float>(KEY_TOP_FRACTION) ?: 0f)
        } else {
            ReadingPosition(savedState.get<Int>(KEY_PAGE) ?: 0, 0f)
        }
    }

    /** Saves the page now (the viewer is leaving the screen). Runs on even if the viewer closes. */
    fun flushProgress() {
        val uri = libraryUri.value ?: return
        val page = currentPage.value ?: return
        appScope.launch { library.saveProgress(uri, page) }
    }

    fun toggleStar() {
        val state = _uiState.value
        val uri = state.libraryUri ?: return
        appScope.launch { library.setStarred(uri, !state.starred) }
    }

    /** Removes a file that can no longer be opened from Caden's library, then calls [onDone]. */
    fun removeMissing(onDone: () -> Unit) {
        val uri = _uiState.value.libraryUri ?: return onDone()
        viewModelScope.launch {
            withContext(NonCancellable) { library.forget(uri) }
            onDone()
        }
    }

    private suspend fun showFailure(uri: String, error: FileError) {
        // Opened from Caden's own lists? Then the file has gone, and the user can tidy it away.
        val entry = library.get(uri)
        _uiState.update {
            it.copy(
                content = ViewerContent.Failed(error),
                libraryUri = entry?.uri,
                libraryName = entry?.displayName,
                missingFromLibrary = entry != null &&
                    (error == FileError.NotFound || error == FileError.PermissionLost),
            )
        }
    }

    /** Adds the file to Recents (finishing even if the viewer closes), then follows its star. */
    private fun record(file: OpenedFile, pageCount: Int?) {
        val recording = appScope.async { library.recordOpen(file, pageCount) }
        viewModelScope.launch {
            when (val result = recording.await()) {
                is RecordResult.Recorded -> {
                    libraryUri.value = result.uri
                    library.observe(result.uri).collect { entry ->
                        _uiState.update { it.copy(libraryUri = entry?.uri, starred = entry?.starred == true) }
                    }
                }
                RecordResult.TooLarge -> _notices.send(ViewerNotice.TOO_LARGE_FOR_RECENTS)
                RecordResult.Failed -> Unit
            }
        }
    }

    private suspend fun contentFor(file: OpenedFile): ViewerContent = when (val kind = file.kind) {
        null -> ViewerContent.Failed(FileError.Unsupported)
        FileKind.PDF -> openPdf(file)
        else -> ViewerContent.NotYet(kind)
    }

    private suspend fun openPdf(file: OpenedFile): ViewerContent {
        val seekable = when (val result = files.openSeekable(file.uri)) {
            is FileResult.Failure -> return ViewerContent.Failed(result.error)
            is FileResult.Success -> result.value
        }
        // Not cancellable, so an opened renderer is never dropped without being closed.
        val opened = withContext(NonCancellable) { PdfDocumentRenderer.open(seekable) }
        return when (opened) {
            is FileResult.Failure -> ViewerContent.Failed(opened.error)
            is FileResult.Success -> {
                val document = opened.value
                if (cleared) {
                    document.close()
                    return ViewerContent.Loading
                }
                val pdfLoader = PdfPageLoader(document).also { loader = it }
                ViewerContent.Pdf(pdfLoader, document.pageSizes)
            }
        }
    }

    override fun onCleared() {
        cleared = true
        flushProgress()
        loader?.close()
        loader = null
    }

    private companion object {
        const val KEY_URI = "viewer_uri"
        const val KEY_PAGE = "viewer_page"
        const val KEY_TOP_PAGE = "viewer_top_page"
        const val KEY_TOP_FRACTION = "viewer_top_fraction"

        /** Room is written this long after the page stops changing. */
        const val PROGRESS_SAVE_DELAY_MS = 500L
    }
}
