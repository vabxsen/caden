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
import com.vabxsen.caden.viewer.office.OfficeCommand
import com.vabxsen.caden.viewer.office.OfficeEvent
import com.vabxsen.caden.viewer.office.OfficeFormat
import com.vabxsen.caden.viewer.pdf.PageSize
import com.vabxsen.caden.viewer.pdf.PdfDocumentRenderer
import com.vabxsen.caden.viewer.pdf.PdfPageLoader
import com.vabxsen.caden.viewer.text.TextDocument
import com.vabxsen.caden.viewer.text.TextMatches
import com.vabxsen.caden.viewer.text.TextSearch
import com.vabxsen.caden.ui.theme.CadenMotion
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream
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

    /**
     * Word, Excel or CSV in the locked-down WebView. [ready] once the page has laid the file out; then
     * Word has a [pageCount] and sheets have their tab names. [generation] goes up when the WebView has to
     * be rebuilt (Android killed its renderer to free memory while Caden was in the background).
     */
    @Immutable
    data class Office(
        val format: OfficeFormat,
        val mimeType: String,
        val ready: Boolean = false,
        val pageCount: Int? = null,
        val sheets: List<String> = emptyList(),
        val activeSheet: Int = 0,
        val generation: Int = 0,
    ) : ViewerContent

    /** A text file, decoded and split into lines. */
    @Immutable
    data class Text(val document: TextDocument) : ViewerContent

    data class Failed(val error: FileError) : ViewerContent
}

/** Where the reader is: the first page on screen and how far into it the screen starts (0 to 1). */
@Immutable
data class ReadingPosition(val page: Int, val offsetFraction: Float)

/**
 * Search inside the open file. [current] is 0-based (-1 with no matches). For text files the view model
 * finds the matches itself ([textMatches]); Word and Excel report them from the WebView.
 */
@Immutable
data class ViewerSearch(
    val open: Boolean = false,
    val query: String = "",
    val current: Int = -1,
    val total: Int = 0,
    val capped: Boolean = false,
    val textMatches: TextMatches? = null,
)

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
    val search: ViewerSearch = ViewerSearch(),
    /** Text files: the monospace font option. */
    val monospace: Boolean = false,
) {
    val title: String? get() = file?.displayName?.takeIf { it.isNotBlank() } ?: libraryName

    /** Search is offered once a Word, Excel, CSV or (non-empty) text file is on screen. */
    val searchable: Boolean
        get() = when (content) {
            is ViewerContent.Office -> content.ready
            is ViewerContent.Text -> !content.document.isEmpty
            else -> false
        }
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

    private val _officeCommands = Channel<OfficeCommand>(Channel.BUFFERED)

    /** Commands for the Word and Excel page (sheet tabs, search), run by the viewer's WebView. */
    val officeCommands: Flow<OfficeCommand> = _officeCommands.receiveAsFlow()

    private val currentPage = MutableStateFlow<Int?>(null)
    private val libraryUri = MutableStateFlow<String?>(null)
    private val searchQuery = MutableStateFlow("")

    private var started = false
    private var cleared = false
    private var recorded = false
    private var loader: PdfPageLoader? = null

    init {
        viewModelScope.launch {
            combine(libraryUri.filterNotNull(), currentPage.filterNotNull()) { uri, page -> uri to page }
                .debounce(PROGRESS_SAVE_DELAY_MS)
                .collect { (uri, page) -> library.saveProgress(uri, page) }
        }
        viewModelScope.launch {
            searchQuery
                // Clearing the query is instant; typing waits for a pause.
                .debounce { if (it.isEmpty()) 0L else CadenMotion.SEARCH_DEBOUNCE_MS }
                .distinctUntilChanged()
                .collectLatest { runSearch(it) }
        }
        _uiState.update { it.copy(monospace = savedState.get<Boolean>(KEY_MONOSPACE) ?: false) }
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
                        // Word and Excel go into Recents once the page has laid them out (onOfficeEvent).
                        is ViewerContent.Office -> _uiState.update { it.copy(content = content) }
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

    /** The spreadsheet tab to show first: the last one shown (after process death), else the first. */
    fun activeSheet(): Int = savedState.get<Int>(KEY_SHEET) ?: 0

    /**
     * Opens the file for the Word and Excel page. Blocking: the WebView calls it on its own loader thread.
     */
    fun openDocumentStream(): FileResult<InputStream> {
        val file = _uiState.value.file ?: return FileResult.Failure(FileError.NotFound)
        return files.openStreamBlocking(file.uri)
    }

    /** Something happened in the Word or Excel viewer. */
    fun onOfficeEvent(event: OfficeEvent) {
        val office = _uiState.value.content as? ViewerContent.Office
        when (event) {
            is OfficeEvent.Loaded -> {
                office ?: return
                _uiState.update {
                    it.copy(
                        content = office.copy(
                            ready = true,
                            pageCount = event.pageCount,
                            sheets = event.sheets,
                            activeSheet = event.activeSheet,
                        ),
                    )
                }
                val file = _uiState.value.file
                if (!recorded && file != null) {
                    recorded = true
                    record(file, event.pageCount)
                }
            }
            is OfficeEvent.Failed -> fail(event.error)
            is OfficeEvent.Scrolled -> {
                onPageChanged(event.page)
                onPositionChanged(ReadingPosition(event.topPage, event.fraction))
            }
            is OfficeEvent.SheetShown -> showSheet(event.index, tellPage = false)
            is OfficeEvent.SearchResult -> _uiState.update {
                if (!it.search.open || it.search.query.isEmpty()) {
                    it
                } else {
                    it.copy(search = it.search.copy(current = event.current, total = event.total, capped = event.capped))
                }
            }
            is OfficeEvent.RendererGone -> when {
                office == null -> Unit
                // Killed to free memory after the file was showing (Caden was in the background): rebuild it once.
                !event.crashed && office.ready && office.generation == 0 -> _uiState.update {
                    it.copy(content = office.copy(ready = false, generation = office.generation + 1))
                }
                // Killed while laying the file out: it needs more memory than the device can give.
                !event.crashed && !office.ready -> fail(FileError.TooLarge)
                else -> fail(FileError.DisplayFailed)
            }
            OfficeEvent.WebViewUnavailable -> fail(FileError.WebViewUnavailable)
            OfficeEvent.Tapped -> Unit
        }
    }

    /** The user picked spreadsheet tab [index]. */
    fun selectSheet(index: Int) = showSheet(index, tellPage = true)

    private fun showSheet(index: Int, tellPage: Boolean) {
        val office = _uiState.value.content as? ViewerContent.Office ?: return
        if (index !in office.sheets.indices) return
        savedState[KEY_SHEET] = index
        _uiState.update { it.copy(content = office.copy(activeSheet = index)) }
        if (tellPage) _officeCommands.trySend(OfficeCommand.ShowSheet(index))
    }

    fun openSearch() {
        if (!_uiState.value.searchable) return
        _uiState.update { it.copy(search = ViewerSearch(open = true)) }
    }

    fun closeSearch() {
        _uiState.update { it.copy(search = ViewerSearch()) }
        searchQuery.value = ""
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.update { it.copy(search = it.search.copy(query = query)) }
        searchQuery.value = query
    }

    /** Moves to the next match ([forward]) or the previous one, wrapping around at either end. */
    fun stepSearch(forward: Boolean) {
        val state = _uiState.value
        val search = state.search
        if (search.total == 0) return
        when (state.content) {
            is ViewerContent.Text -> _uiState.update {
                val step = if (forward) 1 else -1
                it.copy(search = search.copy(current = (search.current + step + search.total) % search.total))
            }
            is ViewerContent.Office -> _officeCommands.trySend(OfficeCommand.Step(forward))
            else -> Unit
        }
    }

    fun toggleMonospace() {
        val monospace = !_uiState.value.monospace
        savedState[KEY_MONOSPACE] = monospace
        _uiState.update { it.copy(monospace = monospace) }
    }

    private suspend fun runSearch(query: String) {
        when (val content = _uiState.value.content) {
            is ViewerContent.Text -> {
                val found = withContext(Dispatchers.Default) { TextSearch.find(content.document.lines, query) }
                _uiState.update {
                    if (!it.search.open) return@update it
                    it.copy(
                        search = it.search.copy(
                            current = if (found.matches.isEmpty()) -1 else 0,
                            total = found.matches.size,
                            capped = found.capped,
                            textMatches = found.takeIf { query.isNotEmpty() },
                        ),
                    )
                }
            }
            is ViewerContent.Office -> {
                if (query.isEmpty()) _uiState.update { it.copy(search = it.search.copy(current = -1, total = 0, capped = false)) }
                if (content.ready) _officeCommands.send(OfficeCommand.Search(query))
            }
            else -> Unit
        }
    }

    private fun fail(error: FileError) {
        val uri = _uiState.value.file?.uri?.toString() ?: return
        viewModelScope.launch { showFailure(uri, error) }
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
                search = ViewerSearch(),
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
        FileKind.DOCX -> ViewerContent.Office(OfficeFormat.DOCX, kind.mimeTypes.first())
        FileKind.XLSX -> ViewerContent.Office(OfficeFormat.XLSX, kind.mimeTypes.first())
        FileKind.CSV -> ViewerContent.Office(OfficeFormat.CSV, kind.mimeTypes.first())
        FileKind.TXT -> openText(file)
    }

    private suspend fun openText(file: OpenedFile): ViewerContent =
        when (val read = files.readStart(file.uri, TextDocument.MAX_BYTES)) {
            is FileResult.Failure -> ViewerContent.Failed(read.error)
            is FileResult.Success -> ViewerContent.Text(
                withContext(Dispatchers.Default) {
                    TextDocument.decode(read.value.bytes, read.value.length, read.value.truncated)
                },
            )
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
        const val KEY_SHEET = "viewer_sheet"
        const val KEY_MONOSPACE = "viewer_monospace"

        /** Room is written this long after the page stops changing. */
        const val PROGRESS_SAVE_DELAY_MS = 500L
    }
}
