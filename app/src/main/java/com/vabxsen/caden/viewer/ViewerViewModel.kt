package com.vabxsen.caden.viewer

import android.os.ParcelFileDescriptor
import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vabxsen.caden.data.ApplicationScope
import com.vabxsen.caden.data.files.Cfb
import com.vabxsen.caden.data.files.DocText
import com.vabxsen.caden.data.files.FileError
import com.vabxsen.caden.data.files.FileKind
import com.vabxsen.caden.data.files.FileRepository
import com.vabxsen.caden.data.files.FileResult
import com.vabxsen.caden.data.files.OpenedFile
import com.vabxsen.caden.data.files.pdf.PdfNavigation
import com.vabxsen.caden.data.files.pdf.PdfOutlineEntry
import com.vabxsen.caden.data.library.LibraryRepository
import com.vabxsen.caden.data.library.RecordResult
import com.vabxsen.caden.data.markup.MarkRepository
import com.vabxsen.caden.data.markup.SignatureRepository
import com.vabxsen.caden.data.settings.PdfPageMode
import com.vabxsen.caden.data.settings.PdfScrollDirection
import com.vabxsen.caden.data.settings.SettingsRepository
import com.vabxsen.caden.viewer.office.Chapter
import com.vabxsen.caden.viewer.office.OfficeCommand
import com.vabxsen.caden.viewer.office.OfficeEvent
import com.vabxsen.caden.viewer.office.OfficeFormat
import com.vabxsen.caden.viewer.pdf.PageSize
import com.vabxsen.caden.viewer.pdf.PdfBackends
import com.vabxsen.caden.viewer.pdf.PdfDocumentRenderer
import com.vabxsen.caden.viewer.pdf.PdfJump
import com.vabxsen.caden.viewer.pdf.PdfMarkupController
import com.vabxsen.caden.viewer.pdf.PdfMatch
import com.vabxsen.caden.viewer.pdf.PdfMatches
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
import kotlinx.coroutines.ensureActive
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
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import javax.inject.Inject
import kotlin.math.roundToInt

/** What the viewer shows. */
sealed interface ViewerContent {
    data object Loading : ViewerContent

    /**
     * A PDF ready to scroll. [canSearch] where the device can search its text. [outline] once read (empty if the
     * file has none); null while it is being read. [canPrint] unless it was opened with a password on a device
     * that can't write it out without one. [markup] holds its highlights, notes, form entries and signatures.
     */
    @Immutable
    data class Pdf(
        val loader: PdfPageLoader,
        val markup: PdfMarkupController,
        val pageSizes: List<PageSize>,
        val canSearch: Boolean,
        val outline: List<PdfOutlineEntry>? = null,
        val canPrint: Boolean = true,
        val locked: Boolean = false,
    ) : ViewerContent

    /**
     * A password-protected PDF on a device that can open one: asking for the password. [wrong] after one
     * that didn't work; [checking] while trying one.
     */
    @Immutable
    data class PdfPassword(val wrong: Boolean = false, val checking: Boolean = false) : ViewerContent

    /**
     * Word, Excel, CSV, PowerPoint or EPUB in the locked-down WebView. [ready] once the page has laid the file
     * out; then Word and PowerPoint have a [pageCount], sheets have their tab names, and a book its [chapters].
     * [generation] goes up when the WebView has to be rebuilt (Android killed its renderer to free memory while
     * Caden was in the background).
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
        /**
         * EPUB: the table of contents, the entry being read (-1 before the first) and how far through (0 to 1).
         * Word: its headings and the one being read.
         */
        val chapters: List<Chapter> = emptyList(),
        val chapter: Int = -1,
        val bookProgress: Float? = null,
    ) : ViewerContent

    /**
     * A text file, decoded and split into lines. [textOnly] for an old Word file, whose text is all Caden shows
     * ("Showing text only").
     */
    @Immutable
    data class Text(val document: TextDocument, val textOnly: Boolean = false) : ViewerContent

    data class Failed(val error: FileError) : ViewerContent
}

/** Where the reader is: the first page on screen and how far into it the screen starts (0 to 1). */
@Immutable
data class ReadingPosition(val page: Int, val offsetFraction: Float)

/**
 * Search inside the open file. [current] is 0-based (-1 with no matches). For text files and PDFs the view
 * model finds the matches itself ([textMatches], [pdfMatches]); Word and Excel report them from the WebView.
 * [searching] while a PDF is still being searched page by page.
 */
@Immutable
data class ViewerSearch(
    val open: Boolean = false,
    val query: String = "",
    val current: Int = -1,
    val total: Int = 0,
    val capped: Boolean = false,
    val textMatches: TextMatches? = null,
    val pdfMatches: PdfMatches? = null,
    val searching: Boolean = false,
) {
    /** The match after [current] ([forward]) or before it, wrapping around at either end; needs a [total] over 0. */
    fun neighbour(forward: Boolean): Int = when {
        forward -> (current + 1) % total
        current <= 0 -> total - 1
        else -> current - 1
    }

    /**
     * The search with the PDF matches [found] so far. [suggested] becomes the current match unless there is one
     * already: the reader may have moved on with Next while later pages were still being searched.
     */
    internal fun withPdfMatches(found: List<PdfMatch>, suggested: Int, capped: Boolean, searching: Boolean) = copy(
        current = if (found.isNotEmpty() && current >= 0) current else suggested,
        total = found.size,
        capped = capped,
        pdfMatches = if (found.isEmpty()) null else PdfMatches(found),
        searching = searching,
    )
}

/** One-off messages for the viewer's snackbar. */
enum class ViewerNotice {
    /** Borrowed from another app and over 300 MB: opened, but not kept in Recents. */
    TOO_LARGE_FOR_RECENTS,

    /** Print was chosen, but the sheet is too big to print from Caden. */
    TOO_LARGE_TO_PRINT,

    /** Print was chosen, but the print service couldn't start. */
    PRINT_FAILED,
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
    /** PDFs: dark page mode for this file (starts from the Settings default). */
    val darkPage: Boolean = false,
    /** PDFs: one page per screen, swiping sideways (Settings). */
    val horizontal: Boolean = false,
    /** PDFs: pages in pairs where the screen is wide enough (the More menu; kept for every file). */
    val twoPages: Boolean = false,
    /** Settings, Keep screen on while reading. */
    val keepScreenOn: Boolean = false,
) {
    val title: String? get() = file?.displayName?.takeIf { it.isNotBlank() } ?: libraryName

    /** Search is offered once a Word, Excel, CSV, PowerPoint, (non-empty) text file or searchable PDF is on screen. */
    val searchable: Boolean
        get() = when (content) {
            is ViewerContent.Office -> content.ready && content.format != OfficeFormat.EPUB
            is ViewerContent.Text -> !content.document.isEmpty
            is ViewerContent.Pdf -> content.canSearch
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
    private val settings: SettingsRepository,
    private val marks: MarkRepository,
    private val signatures: SignatureRepository,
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

    // Conflated: only the latest place to go matters (the page slider sends many while dragging).
    private val _pdfJumps = Channel<PdfJump>(Channel.CONFLATED)

    /** Pages and search matches for the PDF view to move to. */
    val pdfJumps: Flow<PdfJump> = _pdfJumps.receiveAsFlow()

    private val currentPage = MutableStateFlow<Int?>(null)

    /** The PDF page under the middle of the screen, for the page slider (null before the first layout). */
    val pdfPage: StateFlow<Int?> = currentPage.asStateFlow()
    private val currentZoom = MutableStateFlow<Float?>(null)
    private val libraryUri = MutableStateFlow<String?>(null)

    /** The key a PDF's highlights are kept under: its Recents entry, or the address it came from if it has none. */
    private val markKey = MutableStateFlow<String?>(null)

    /** EPUB: where the reader is (CFI) and how far through, 0 to 100. Saved like a PDF's page. */
    private val bookPosition = MutableStateFlow<Pair<String, Int>?>(null)
    private val searchQuery = MutableStateFlow("")

    private var started = false
    private var cleared = false
    private var recorded = false
    private var loader: PdfPageLoader? = null

    init {
        viewModelScope.launch {
            combine(libraryUri.filterNotNull(), currentPage.filterNotNull(), currentZoom) { uri, page, zoom ->
                Triple(uri, page, zoom)
            }
                .debounce(PROGRESS_SAVE_DELAY_MS)
                .collect { (uri, page, zoom) -> library.saveProgress(uri, page, zoom) }
        }
        viewModelScope.launch {
            combine(libraryUri.filterNotNull(), bookPosition.filterNotNull()) { uri, place -> uri to place }
                .debounce(PROGRESS_SAVE_DELAY_MS)
                .collect { (uri, place) -> library.saveBookPosition(uri, place.second, place.first) }
        }
        viewModelScope.launch {
            settings.settings.collect { reader ->
                // Dark page starts from the Settings default, then belongs to this file until it closes.
                if (savedState.get<Boolean>(KEY_DARK) == null) savedState[KEY_DARK] = reader.defaultPdfMode == PdfPageMode.DARK_PAGE
                _uiState.update {
                    it.copy(
                        darkPage = savedState.get<Boolean>(KEY_DARK) ?: false,
                        horizontal = reader.pdfScrollDirection == PdfScrollDirection.HORIZONTAL,
                        twoPages = reader.pdfTwoPages,
                        keepScreenOn = reader.keepScreenOn,
                    )
                }
            }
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
            savedState.remove<Float>(KEY_ZOOM)
            savedState.remove<Float>(KEY_PAN)
            savedState.remove<String>(KEY_BOOK_POSITION)
        }
        viewModelScope.launch {
            when (val described = files.describe(uri, target.mimeHint)) {
                is FileResult.Failure -> showFailure(uri.toString(), described.error)
                is FileResult.Success -> {
                    val file = described.value
                    _uiState.update { it.copy(file = file) }
                    if (freshOpen) {
                        library.find(file)?.let { entry ->
                            // An EPUB's lastPage is a percentage; its place is the CFI.
                            if (entry.type != FileKind.EPUB) entry.lastPage?.let { savedState[KEY_PAGE] = it }
                            entry.zoom?.let { savedState[KEY_ZOOM] = it }
                            entry.position?.let { savedState[KEY_BOOK_POSITION] = it }
                        }
                    }
                    // So paging doesn't write over the saved zoom with "none".
                    currentZoom.value = savedState.get<Float>(KEY_ZOOM)
                    when (val content = contentFor(file)) {
                        ViewerContent.Loading -> Unit
                        is ViewerContent.Failed -> showFailure(uri.toString(), content.error)
                        // Word and Excel go into Recents once the page has laid them out (onOfficeEvent);
                        // a locked PDF once it opens with its password.
                        is ViewerContent.Office, is ViewerContent.PdfPassword -> _uiState.update { it.copy(content = content) }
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

    /** PDF zoom and sideways position to start at: kept across rotation, else the zoom saved for this file. */
    fun initialZoom(): Pair<Float, Float> =
        (savedState.get<Float>(KEY_ZOOM) ?: 1f) to (savedState.get<Float>(KEY_PAN) ?: 0f)

    /** PDF zoom or pan settled (vertical mode); the zoom goes to Room with the page. */
    fun onZoomChanged(zoom: Float, panFraction: Float) {
        savedState[KEY_ZOOM] = zoom
        savedState[KEY_PAN] = panFraction
        currentZoom.value = zoom
    }

    /** Moves the PDF to [page] (slider, thumbnails, Jump to page). */
    fun jumpToPage(page: Int) {
        val pdf = _uiState.value.content as? ViewerContent.Pdf ?: return
        _pdfJumps.trySend(PdfJump.ToPage(page.coerceIn(0, pdf.pageSizes.size - 1)))
    }

    /** Moves the PDF to [y] points down [page] (a link inside the document, an outline entry); null for its top. */
    fun jumpToPlace(page: Int, y: Float?) {
        val pdf = _uiState.value.content as? ViewerContent.Pdf ?: return
        if (page !in pdf.pageSizes.indices) return
        _pdfJumps.trySend(PdfJump.ToPlace(page, y))
    }

    fun toggleDarkPage() {
        val dark = !_uiState.value.darkPage
        savedState[KEY_DARK] = dark
        _uiState.update { it.copy(darkPage = dark) }
    }

    /** Tries [password] on a locked PDF. It is kept only for this attempt, never saved. */
    fun submitPassword(password: String) {
        val state = _uiState.value
        val prompt = state.content as? ViewerContent.PdfPassword ?: return
        val file = state.file ?: return
        if (prompt.checking) return
        _uiState.update { it.copy(content = prompt.copy(checking = true)) }
        viewModelScope.launch {
            when (val content = openPdf(file, password)) {
                is ViewerContent.Failed -> showFailure(file.uri.toString(), content.error)
                is ViewerContent.Pdf -> {
                    _uiState.update { it.copy(content = content) }
                    record(file, pageCount = content.pageSizes.size)
                }
                else -> _uiState.update { it.copy(content = content) }
            }
        }
    }

    /** The spreadsheet tab to show first: the last one shown (after process death), else the first. */
    fun activeSheet(): Int = savedState.get<Int>(KEY_SHEET) ?: 0

    /** EPUB: where to open the book (an EPUB CFI): the spot read last, or null for the start. */
    fun bookPosition(): String? = savedState.get<String>(KEY_BOOK_POSITION)

    /**
     * Print: writes the open PDF into the print service's file. The file is streamed as it is; a PDF opened with
     * its password is written out without it (the print service can't open it otherwise).
     */
    suspend fun writePdfForPrint(destination: ParcelFileDescriptor): Boolean {
        val pdf = _uiState.value.content as? ViewerContent.Pdf ?: return false
        if (pdf.locked) return pdf.loader.document.writeUnlocked(destination)
        val file = _uiState.value.file ?: return false
        return withContext(Dispatchers.IO) {
            when (val opened = files.openStreamBlocking(file.uri)) {
                is FileResult.Failure -> false
                is FileResult.Success -> try {
                    opened.value.use { input ->
                        // Doesn't take ownership of the descriptor: the print service closes it.
                        FileOutputStream(destination.fileDescriptor).use { output ->
                            val buffer = ByteArray(PRINT_COPY_BUFFER)
                            while (true) {
                                ensureActive()
                                val read = input.read(buffer)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                            }
                        }
                    }
                    true
                } catch (_: IOException) {
                    false
                }
            }
        }
    }

    /** Print for Word and sheets: the page prints itself through its WebView. */
    fun printOffice(jobName: String) {
        val office = _uiState.value.content as? ViewerContent.Office ?: return
        if (office.ready && (office.format == OfficeFormat.DOCX || office.format.sheet)) {
            _officeCommands.trySend(OfficeCommand.Print(jobName))
        }
    }

    /** Printing couldn't start: say why. */
    fun onPrintFailed(tooLarge: Boolean) {
        _notices.trySend(if (tooLarge) ViewerNotice.TOO_LARGE_TO_PRINT else ViewerNotice.PRINT_FAILED)
    }

    /** PDFs: pages in pairs, or one at a time again. Remembered for every PDF. */
    fun toggleTwoPages() {
        val on = !_uiState.value.twoPages
        appScope.launch { settings.setPdfTwoPages(on) }
    }

    /** EPUB: opens chapter [index] from the chapter list. Word: scrolls to heading [index]. */
    fun goToChapter(index: Int) {
        val office = _uiState.value.content as? ViewerContent.Office ?: return
        if (office.ready && index in office.chapters.indices) _officeCommands.trySend(OfficeCommand.GoToChapter(index))
    }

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
                            chapters = event.chapters,
                        ),
                    )
                }
                val file = _uiState.value.file
                if (!recorded && file != null) {
                    recorded = true
                    // A book's progress is a percentage (see RecentFile.lastPage).
                    record(file, if (office.format == OfficeFormat.EPUB) BOOK_PAGE_COUNT else event.pageCount)
                }
            }
            is OfficeEvent.Located -> {
                office ?: return
                savedState[KEY_BOOK_POSITION] = event.position
                val chapter = event.chapter.takeIf { it in office.chapters.indices } ?: -1
                _uiState.update { it.copy(content = office.copy(chapter = chapter, bookProgress = event.fraction)) }
                bookPosition.value = event.position to (event.fraction * BOOK_PAGE_COUNT).roundToInt()
            }
            is OfficeEvent.Failed -> fail(event.error)
            is OfficeEvent.Scrolled -> {
                onPageChanged(event.page)
                onPositionChanged(ReadingPosition(event.topPage, event.fraction))
                val heading = event.heading
                if (office != null && heading != null && office.chapter != heading) {
                    _uiState.update { state ->
                        val current = state.content as? ViewerContent.Office ?: return@update state
                        state.copy(content = current.copy(chapter = heading.takeIf { it in current.chapters.indices } ?: -1))
                    }
                }
            }
            is OfficeEvent.SheetShown -> showSheet(event.index, tellPage = false)
            is OfficeEvent.PrintFailed -> onPrintFailed(event.tooLarge)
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
            is ViewerContent.Text -> _uiState.update { it.copy(search = search.copy(current = search.neighbour(forward))) }
            is ViewerContent.Office -> _officeCommands.trySend(OfficeCommand.Step(forward))
            is ViewerContent.Pdf -> {
                val matches = search.pdfMatches ?: return
                val next = search.neighbour(forward)
                _uiState.update { it.copy(search = it.search.copy(current = next)) }
                _pdfJumps.trySend(PdfJump.ToMatch(matches.matches[next]))
            }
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
            is ViewerContent.Pdf -> searchPdf(content.loader.document, query)
            else -> Unit
        }
    }

    /**
     * Searches the PDF page by page, showing matches as they are found. The current match is the first one
     * from the page being read onwards (else the first in the document), and the view moves to it.
     * Cancelled by the next query.
     */
    private suspend fun searchPdf(document: PdfDocumentRenderer, query: String) {
        fun publish(found: List<PdfMatch>, suggested: Int, capped: Boolean, searching: Boolean) = _uiState.update {
            if (!it.search.open) return@update it
            it.copy(search = it.search.withPdfMatches(found, suggested, capped, searching))
        }
        if (query.isBlank()) {
            publish(emptyList(), suggested = -1, capped = false, searching = false)
            return
        }
        publish(emptyList(), suggested = -1, capped = false, searching = true)
        val from = currentPage.value ?: 0
        val found = mutableListOf<PdfMatch>()
        // -1 until there is a match to show first. Next and Previous may choose one before that.
        var current = -1
        var capped = false
        for (page in 0 until document.pageCount) {
            val boxes = document.search(page, query)
            if (boxes.isEmpty()) continue
            val firstOnPage = found.size
            for (match in boxes) {
                if (found.size >= MAX_PDF_MATCHES) {
                    capped = true
                    break
                }
                found += PdfMatch(page, match)
            }
            if (current == -1) current = _uiState.value.search.current
            if (current == -1 && page >= from && found.size > firstOnPage) {
                current = firstOnPage
                _pdfJumps.trySend(PdfJump.ToMatch(found[current]))
            }
            publish(found.toList(), current, capped, searching = !capped)
            if (capped) break
        }
        if (current == -1) current = _uiState.value.search.current
        if (current == -1 && found.isNotEmpty()) {
            current = 0
            _pdfJumps.trySend(PdfJump.ToMatch(found[0]))
        }
        publish(found.toList(), current, capped, searching = false)
    }

    private fun fail(error: FileError) {
        val uri = _uiState.value.file?.uri?.toString() ?: return
        viewModelScope.launch { showFailure(uri, error) }
    }

    /** Saves the page and zoom now (the viewer is leaving the screen). Runs on even if the viewer closes. */
    fun flushProgress() {
        val uri = libraryUri.value ?: return
        bookPosition.value?.let { (position, percent) -> appScope.launch { library.saveBookPosition(uri, percent, position) } }
        val page = currentPage.value ?: return
        val zoom = currentZoom.value
        appScope.launch { library.saveProgress(uri, page, zoom) }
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
                    markKey.value = result.uri
                    library.observe(result.uri).collect { entry ->
                        _uiState.update { it.copy(libraryUri = entry?.uri, starred = entry?.starred == true) }
                    }
                }
                RecordResult.TooLarge -> {
                    markKey.value = file.uri.toString()
                    _notices.send(ViewerNotice.TOO_LARGE_FOR_RECENTS)
                }
                RecordResult.Failed -> markKey.value = file.uri.toString()
            }
        }
    }

    private suspend fun contentFor(file: OpenedFile): ViewerContent = when (val kind = file.kind) {
        null -> ViewerContent.Failed(FileError.Unsupported)
        FileKind.PDF -> openPdf(file)
        FileKind.DOCX -> ViewerContent.Office(OfficeFormat.DOCX, kind.mimeTypes.first())
        FileKind.XLSX -> ViewerContent.Office(OfficeFormat.XLSX, kind.mimeTypes.first())
        FileKind.XLS -> ViewerContent.Office(OfficeFormat.XLS, kind.mimeTypes.first())
        FileKind.CSV -> ViewerContent.Office(OfficeFormat.CSV, kind.mimeTypes.first())
        FileKind.PPTX -> ViewerContent.Office(OfficeFormat.PPTX, kind.mimeTypes.first())
        FileKind.EPUB -> ViewerContent.Office(OfficeFormat.EPUB, kind.mimeTypes.first())
        FileKind.TXT -> openText(file)
        FileKind.DOC -> openDoc(file)
    }

    /** An old Word file: its text only (see [DocText]). The file is mapped, not loaded, so size matters little. */
    private suspend fun openDoc(file: OpenedFile): ViewerContent =
        when (val mapped = files.map(file.uri, MAX_DOC_BYTES)) {
            is FileResult.Failure -> ViewerContent.Failed(mapped.error)
            is FileResult.Success -> withContext(Dispatchers.Default) {
                val cfb = Cfb.parse(mapped.value) ?: return@withContext ViewerContent.Failed(FileError.Corrupt)
                when (val extracted = DocText.extract(cfb)) {
                    is FileResult.Failure -> ViewerContent.Failed(extracted.error)
                    is FileResult.Success -> ViewerContent.Text(
                        TextDocument.split(extracted.value.text, extracted.value.truncated, Charsets.UTF_16LE),
                        textOnly = true,
                    )
                }
            }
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

    /**
     * Opens a PDF, with [password] when the user typed one. A locked PDF asks for its password where the
     * device can open one, else says it can't be opened here.
     */
    private suspend fun openPdf(file: OpenedFile, password: String? = null): ViewerContent {
        val seekable = when (val result = files.openSeekable(file.uri)) {
            is FileResult.Failure -> return ViewerContent.Failed(result.error)
            is FileResult.Success -> result.value
        }
        // Not cancellable, so an opened renderer is never dropped without being closed.
        val opened = withContext(NonCancellable) { PdfDocumentRenderer.open(seekable, password) }
        return when (opened) {
            is FileResult.Failure -> if (opened.error == FileError.PasswordProtected && PdfBackends.hasNewApis) {
                ViewerContent.PdfPassword(wrong = password != null)
            } else {
                ViewerContent.Failed(opened.error)
            }
            is FileResult.Success -> {
                val document = opened.value
                if (cleared) {
                    document.close()
                    return ViewerContent.Loading
                }
                val pdfLoader = PdfPageLoader(document).also { loader = it }
                readNavigation(file, password, pdfLoader)
                ViewerContent.Pdf(
                    loader = pdfLoader,
                    markup = PdfMarkupController(
                        loader = pdfLoader,
                        scope = viewModelScope,
                        markRepository = marks,
                        signatureRepository = signatures,
                        files = files,
                        fileKey = markKey.filterNotNull(),
                    ),
                    pageSizes = document.pageSizes,
                    canSearch = document.canSearch,
                    canPrint = password == null || document.canWriteUnlocked,
                    locked = password != null,
                )
            }
        }
    }

    /**
     * Opens Caden's own reader of the PDF's outline and links (Android has no outline API) once the PDF shows,
     * then reads the outline. [password] is used for this and not kept.
     */
    private fun readNavigation(file: OpenedFile, password: String?, pdfLoader: PdfPageLoader) {
        viewModelScope.launch {
            val navigation = when (val mapped = files.map(file.uri, MAX_NAVIGATION_BYTES)) {
                is FileResult.Failure -> null
                is FileResult.Success -> withContext(Dispatchers.IO) {
                    PdfNavigation.open(mapped.value, password, pdfLoader.pageCount)
                }
            }
            pdfLoader.navigation = navigation
            val outline = navigation?.let { withContext(Dispatchers.IO) { it.outline() } }.orEmpty()
            _uiState.update { state ->
                val pdf = state.content as? ViewerContent.Pdf
                if (pdf?.loader === pdfLoader) state.copy(content = pdf.copy(outline = outline)) else state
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
        const val KEY_DARK = "viewer_dark_page"
        const val KEY_ZOOM = "viewer_zoom"
        const val KEY_PAN = "viewer_pan"
        const val KEY_BOOK_POSITION = "viewer_book_position"

        /** A book's progress is kept as a percentage: "page" 0 to 100 of 100. */
        const val BOOK_PAGE_COUNT = 100

        /** Old Word files up to this size are read (they are mapped, so this is about address space). */
        const val MAX_DOC_BYTES = 256L * 1024 * 1024

        /**
         * PDFs up to this size get an outline and Caden's own link reading. The file is mapped, not loaded, so this
         * is about address space (32-bit phones have little).
         */
        const val MAX_NAVIGATION_BYTES = 512L * 1024 * 1024

        /** Bytes copied at a time when streaming a PDF to the print service. */
        private const val PRINT_COPY_BUFFER = 64 * 1024

        /** PDF search stops after this many matches ("1000+"). */
        const val MAX_PDF_MATCHES = 1_000

        /** Room is written this long after the page stops changing. */
        const val PROGRESS_SAVE_DELAY_MS = 500L
    }
}
