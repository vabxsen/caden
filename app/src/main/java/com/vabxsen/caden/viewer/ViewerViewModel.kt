package com.vabxsen.caden.viewer

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vabxsen.caden.data.files.FileError
import com.vabxsen.caden.data.files.FileKind
import com.vabxsen.caden.data.files.FileRepository
import com.vabxsen.caden.data.files.FileResult
import com.vabxsen.caden.data.files.OpenedFile
import com.vabxsen.caden.viewer.pdf.PageSize
import com.vabxsen.caden.viewer.pdf.PdfDocumentRenderer
import com.vabxsen.caden.viewer.pdf.PdfPageLoader
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

@Immutable
data class ViewerUiState(
    /** Null until the file's name and type are known (or if it can't be read at all). */
    val file: OpenedFile? = null,
    val content: ViewerContent = ViewerContent.Loading,
)

/**
 * Opens one file for [ViewerActivity]. The open document and its bitmap cache live here, so rotation
 * and split-screen resizes keep them (no reload flash). The reading position is kept in
 * [SavedStateHandle], so it also survives process death. It is stored as a page plus a fraction of
 * that page, so it lands on the same spot when the page width changes.
 */
@HiltViewModel
class ViewerViewModel @Inject constructor(
    private val files: FileRepository,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ViewerUiState())
    val uiState: StateFlow<ViewerUiState> = _uiState.asStateFlow()

    private var started = false
    private var cleared = false
    private var loader: PdfPageLoader? = null

    /** Opens [target]. Later calls (after rotation) are ignored. */
    fun open(target: ViewerTarget) {
        if (started) return
        started = true
        val uri = target.uri
        if (uri == null) {
            _uiState.value = ViewerUiState(content = ViewerContent.Failed(FileError.NotFound))
            return
        }
        // A recreated activity for the same file keeps its page; a different file starts at the top.
        if (savedState.get<String>(KEY_URI) != uri.toString()) {
            savedState[KEY_URI] = uri.toString()
            savedState[KEY_PAGE] = 0
            savedState.remove<Int>(KEY_TOP_PAGE)
            savedState.remove<Float>(KEY_TOP_FRACTION)
        }
        viewModelScope.launch {
            when (val described = files.describe(uri, target.mimeHint)) {
                is FileResult.Failure ->
                    _uiState.value = ViewerUiState(content = ViewerContent.Failed(described.error))
                is FileResult.Success -> {
                    val file = described.value
                    _uiState.value = ViewerUiState(file = file)
                    _uiState.value = ViewerUiState(file = file, content = contentFor(file))
                }
            }
        }
    }

    /** The page under the middle of the screen changed. Phase 3 also saves it to Room. */
    fun onPageChanged(page: Int) {
        savedState[KEY_PAGE] = page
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
        loader?.close()
        loader = null
    }

    private companion object {
        const val KEY_URI = "viewer_uri"
        const val KEY_PAGE = "viewer_page"
        const val KEY_TOP_PAGE = "viewer_top_page"
        const val KEY_TOP_FRACTION = "viewer_top_fraction"
    }
}
