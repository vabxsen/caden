package com.vabxsen.caden.viewer

import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.os.Build
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.ReportDrawnWhen
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import android.os.ParcelFileDescriptor
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vabxsen.caden.R
import com.vabxsen.caden.data.files.OpenedFile
import com.vabxsen.caden.data.files.pdf.PdfOutlineEntry
import com.vabxsen.caden.ui.components.CadenButton
import com.vabxsen.caden.ui.components.CadenDialog
import com.vabxsen.caden.ui.components.CadenSnackbarHost
import com.vabxsen.caden.ui.components.SectionLabel
import com.vabxsen.caden.ui.components.showReplacing
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenMotion
import com.vabxsen.caden.ui.theme.CadenTheme
import com.vabxsen.caden.viewer.office.EpubBook
import com.vabxsen.caden.viewer.office.EpubControls
import com.vabxsen.caden.viewer.office.OfficeFormat
import com.vabxsen.caden.viewer.office.OfficeHooks
import com.vabxsen.caden.viewer.office.Spreadsheet
import com.vabxsen.caden.viewer.office.WordDocument
import com.vabxsen.caden.viewer.pdf.JumpToPageDialog
import com.vabxsen.caden.viewer.pdf.PageSize
import com.vabxsen.caden.viewer.pdf.PdfControls
import com.vabxsen.caden.viewer.pdf.MarkupPanel
import com.vabxsen.caden.viewer.pdf.MarkupTool
import com.vabxsen.caden.viewer.pdf.PdfControlsHeight
import com.vabxsen.caden.viewer.pdf.PdfHooks
import com.vabxsen.caden.viewer.pdf.PdfLinkTarget
import com.vabxsen.caden.viewer.pdf.PdfLook
import com.vabxsen.caden.viewer.pdf.PdfMarkupDialogs
import com.vabxsen.caden.viewer.pdf.PdfMarkupUiState
import com.vabxsen.caden.viewer.pdf.SaveCopyResult
import com.vabxsen.caden.viewer.pdf.SignaturePlacementBar
import com.vabxsen.caden.viewer.pdf.rememberPdfMarkupHooks
import com.vabxsen.caden.viewer.pdf.PdfPager
import com.vabxsen.caden.viewer.pdf.PdfPages
import com.vabxsen.caden.viewer.pdf.PdfPasswordPrompt
import com.vabxsen.caden.viewer.pdf.ThumbnailsSheet
import com.vabxsen.caden.viewer.text.TextOnlyNote
import com.vabxsen.caden.viewer.text.TextViewer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow

/** The viewer: top bar (or search bar), the document (or a message), File info and snackbars. */
@Composable
fun ViewerScreen(viewModel: ViewerViewModel, onBack: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val pdfPage by viewModel.pdfPage.collectAsStateWithLifecycle()
    val callbacks = remember(viewModel, onBack) {
        ViewerCallbacks(
            onBack = onBack,
            onJumpToPage = viewModel::jumpToPage,
            onGoToPlace = viewModel::jumpToPlace,
            onToggleDark = viewModel::toggleDarkPage,
            onSubmitPassword = viewModel::submitPassword,
            onToggleStar = viewModel::toggleStar,
            onRemoveMissing = { viewModel.removeMissing(onBack) },
            onOpenSearch = viewModel::openSearch,
            onCloseSearch = viewModel::closeSearch,
            onSearchQuery = viewModel::onSearchQueryChanged,
            onSearchStep = viewModel::stepSearch,
            onToggleMonospace = viewModel::toggleMonospace,
            onGoToChapter = viewModel::goToChapter,
            onToggleTwoPages = viewModel::toggleTwoPages,
            onWritePdfForPrint = viewModel::writePdfForPrint,
            onPrintOffice = viewModel::printOffice,
            onPrintFailed = viewModel::onPrintFailed,
        )
    }
    val pdfHooks = remember(viewModel) {
        PdfHooks(
            readingPosition = viewModel::readingPosition,
            initialZoom = viewModel::initialZoom,
            jumps = viewModel.pdfJumps,
            onPageChanged = viewModel::onPageChanged,
            onPositionChanged = viewModel::onPositionChanged,
            onZoomChanged = viewModel::onZoomChanged,
        )
    }
    val officeHooks = remember(viewModel) {
        OfficeHooks(
            openDocument = viewModel::openDocumentStream,
            readingPosition = viewModel::readingPosition,
            bookPosition = viewModel::bookPosition,
            activeSheet = viewModel::activeSheet,
            commands = viewModel.officeCommands,
            onEvent = viewModel::onOfficeEvent,
            onSelectSheet = viewModel::selectSheet,
        )
    }
    ViewerContentScreen(
        state = state,
        pdfPage = pdfPage ?: viewModel.readingPosition().page,
        notices = viewModel.notices,
        callbacks = callbacks,
        pdfHooks = pdfHooks,
        officeHooks = officeHooks,
    )
}

/** Everything the viewer screen can ask of its view model. */
private class ViewerCallbacks(
    val onBack: () -> Unit,
    val onJumpToPage: (Int) -> Unit,
    val onGoToPlace: (page: Int, y: Float?) -> Unit,
    val onToggleDark: () -> Unit,
    val onSubmitPassword: (String) -> Unit,
    val onToggleStar: () -> Unit,
    val onRemoveMissing: () -> Unit,
    val onOpenSearch: () -> Unit,
    val onCloseSearch: () -> Unit,
    val onSearchQuery: (String) -> Unit,
    val onSearchStep: (Boolean) -> Unit,
    val onToggleMonospace: () -> Unit,
    val onGoToChapter: (Int) -> Unit,
    val onToggleTwoPages: () -> Unit,
    val onWritePdfForPrint: suspend (ParcelFileDescriptor) -> Boolean,
    val onPrintOffice: (jobName: String) -> Unit,
    val onPrintFailed: (tooLarge: Boolean) -> Unit,
)

@Composable
private fun ViewerContentScreen(
    state: ViewerUiState,
    pdfPage: Int,
    notices: Flow<ViewerNotice>,
    callbacks: ViewerCallbacks,
    pdfHooks: PdfHooks,
    officeHooks: OfficeHooks,
) {
    val colors = CadenTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val tooLargeMessage = stringResource(R.string.viewer_too_large_for_recents)
    val tooLargeToPrint = stringResource(R.string.viewer_print_too_large)
    val printFailed = stringResource(R.string.viewer_print_failed)
    LaunchedEffect(notices) {
        notices.collect { notice ->
            val message = when (notice) {
                ViewerNotice.TOO_LARGE_FOR_RECENTS -> tooLargeMessage
                ViewerNotice.TOO_LARGE_TO_PRINT -> tooLargeToPrint
                ViewerNotice.PRINT_FAILED -> printFailed
            }
            snackbarHostState.showReplacing(scope, message)
        }
    }
    var chromeVisible by rememberSaveable { mutableStateOf(true) }
    var showInfo by rememberSaveable { mutableStateOf(false) }
    var showThumbnails by rememberSaveable { mutableStateOf(false) }
    var showJump by rememberSaveable { mutableStateOf(false) }
    var showContents by rememberSaveable { mutableStateOf(false) }

    val file = state.file
    val content = state.content
    // Android's "fully drawn" time for opening a file: its first page or its laid-out content is on screen.
    ReportDrawnWhen {
        when (content) {
            ViewerContent.Loading -> false
            is ViewerContent.Pdf -> content.loader.anyShown
            is ViewerContent.Office -> content.ready
            else -> true
        }
    }
    // PDF highlights, notes, forms and signatures.
    val markup = (content as? ViewerContent.Pdf)?.markup
    val markupUi = remember(markup) { PdfMarkupUiState() }
    val markupState = markup?.state?.collectAsStateWithLifecycle()?.value
    val placing = markupState?.placing
    // The Mark up panel, docked under the pages in place of the controls.
    val markupOpen = markup != null && markupUi.panelOpen
    // How tall the bottom panel on show is (above the navigation bar), so the pages and snackbar keep clear of it.
    var bottomPanel by remember { mutableStateOf(PdfControlsHeight) }
    val onPanelHeight: (Dp) -> Unit = { bottomPanel = it }
    val book = content as? ViewerContent.Office
    val isBook = book?.format == OfficeFormat.EPUB
    val isWord = book?.format == OfficeFormat.DOCX && book.ready
    // Pages in pairs need room: landscape, or a window at least 600 dp wide (a tablet, a foldable opened up).
    val wideWindow = rememberWideWindow()
    val twoPages = state.twoPages && wideWindow && content is ViewerContent.Pdf && content.pageSizes.size > 1
    // Tapping hides the bar only while reading pages (PDF, Word, PowerPoint and books); search always keeps it.
    val pagedDocument = content is ViewerContent.Pdf || book?.format?.paged == true || isBook
    val barVisible = chromeVisible || !pagedDocument || state.search.open || markupOpen
    // The PDF and book controls come and go with the top bar, and make way for the search bar.
    val controlsVisible = (content is ViewerContent.Pdf || (isBook && book.ready)) && barVisible && !state.search.open
    FullScreenEffect(fullScreen = !barVisible)
    KeepScreenOnEffect(state.keepScreenOn)
    BackHandler(enabled = state.search.open, onBack = callbacks.onCloseSearch)
    // Form entries and signatures live only in a saved copy: ask before they are lost.
    val unsaved = markupState?.unsaved == true
    BackHandler(enabled = unsaved && placing == null && !state.search.open) { markupUi.confirmLeave = true }
    BackHandler(enabled = markupOpen && placing == null && !state.search.open) { markupUi.panelOpen = false }
    BackHandler(enabled = placing != null) { markup?.cancelPlacing() }
    val onBackPressed: () -> Unit = { if (unsaved) markupUi.confirmLeave = true else callbacks.onBack() }

    val noOtherApp = stringResource(R.string.viewer_no_other_app)
    val cantShare = stringResource(R.string.viewer_cant_share)
    val shareLabel = stringResource(R.string.viewer_share)
    // Raw file:// paths can't be handed to other apps on modern Android, and a missing file can't be either.
    val canHandOff = file != null && file.uri.scheme == ContentResolver.SCHEME_CONTENT && !state.missingFromLibrary
    val openWithAnotherApp: () -> Unit = {
        if (file != null && !ViewerIntents.openWithAnotherApp(context, file.uri, file.shareMimeType)) {
            snackbarHostState.showReplacing(scope, noOtherApp)
        }
    }
    val share: () -> Unit = {
        if (file != null && !ViewerIntents.share(context, file.uri, file.shareMimeType, shareLabel)) {
            snackbarHostState.showReplacing(scope, cantShare)
        }
    }
    // PDF text and links.
    var linkAddress by rememberSaveable { mutableStateOf<String?>(null) }
    val copiedMessage = stringResource(R.string.pdf_copied)
    val unsupportedLink = stringResource(R.string.pdf_link_unsupported)
    val noLinkApp = stringResource(R.string.pdf_link_no_app)
    val onPdfLink: (PdfLinkTarget) -> Unit = { target ->
        when (target) {
            is PdfLinkTarget.Page -> callbacks.onGoToPlace(target.page, target.y)
            is PdfLinkTarget.Address -> if (ViewerIntents.canOpenLink(target.uri)) {
                linkAddress = target.uri.toString()
            } else {
                snackbarHostState.showReplacing(scope, unsupportedLink)
            }
        }
    }
    val onPdfCopy: (String) -> Unit = { text ->
        ViewerIntents.copyText(context, state.title.orEmpty(), text)
        // Android 13 and later show their own confirmation.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) snackbarHostState.showReplacing(scope, copiedMessage)
    }
    // Save a copy: the system's save screen, then the copy is written in the background.
    val untitled = stringResource(R.string.viewer_untitled)
    val baseName = (state.title ?: untitled).let { if (it.endsWith(PDF_EXTENSION, ignoreCase = true)) it.dropLast(PDF_EXTENSION.length) else it }
    val copyName = when {
        markupState?.signatures?.isNotEmpty() == true -> stringResource(R.string.save_copy_name_signed, baseName)
        markupState?.formEdited == true -> stringResource(R.string.save_copy_name_filled, baseName)
        else -> stringResource(R.string.save_copy_name_marked, baseName)
    }
    val savedMessage = stringResource(R.string.save_copy_saved)
    val saveFailedMessage = stringResource(R.string.save_copy_failed)
    val openCopyLabel = stringResource(R.string.save_copy_open)
    val saveCopyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(PDF_MIME)) { uri ->
        if (uri != null) markup?.saveCopyTo(uri) else markupUi.leaveAfterSave = false
    }
    val saveCopy: () -> Unit = {
        try {
            saveCopyLauncher.launch(copyName)
        } catch (_: ActivityNotFoundException) {
            markupUi.leaveAfterSave = false
            snackbarHostState.showReplacing(scope, saveFailedMessage)
        }
    }
    LaunchedEffect(markup) {
        markup?.saved?.collect { result ->
            when (result) {
                is SaveCopyResult.Saved -> if (markupUi.leaveAfterSave) {
                    callbacks.onBack()
                } else {
                    snackbarHostState.showReplacing(scope, savedMessage, openCopyLabel) {
                        ViewerIntents.open(context, result.uri, PDF_MIME)
                    }
                }
                SaveCopyResult.Failed -> {
                    markupUi.leaveAfterSave = false
                    snackbarHostState.showReplacing(scope, saveFailedMessage)
                }
            }
        }
    }
    val openWithAction = MessageAction(stringResource(R.string.viewer_open_with), R.drawable.ic_open_external, openWithAnotherApp)
    // Print: PDFs (unless locked where they can't be unlocked for it), Word, sheets and text.
    val jobName = ViewerPrint.jobName(state.title ?: untitled)
    val print: (() -> Unit)? = when {
        content is ViewerContent.Pdf && content.canPrint -> {
            {
                if (!ViewerPrint.printPdf(context, jobName, content.pageSizes.size, callbacks.onWritePdfForPrint)) {
                    callbacks.onPrintFailed(false)
                }
            }
        }
        book != null && book.ready && (book.format == OfficeFormat.DOCX || book.format.sheet) -> {
            { callbacks.onPrintOffice(jobName) }
        }
        content is ViewerContent.Text && !content.document.isEmpty -> {
            {
                when {
                    content.document.charCount > ViewerPrint.MAX_TEXT_CHARS -> callbacks.onPrintFailed(true)
                    !ViewerPrint.printText(context, jobName, content.document, state.monospace) {
                        callbacks.onPrintFailed(false)
                    } -> callbacks.onPrintFailed(false)
                }
            }
        }
        else -> null
    }
    // There are form entries or signatures, or marks this device can write, and no copy is being written.
    val canSaveCopy = markup != null && markupState != null && !markupState.saving && (
        markupState.formEdited || markupState.signatures.isNotEmpty() ||
            (markup.canWriteMarkup && markupState.marks.isNotEmpty())
        )
    // Reading options that don't need another app.
    val readingMenu = listOfNotNull(
        ViewerAction(stringResource(R.string.viewer_contents), R.drawable.ic_list) { showContents = true }
            .takeIf { content is ViewerContent.Pdf || isWord },
        ViewerAction(
            label = stringResource(if (twoPages) R.string.pdf_one_page else R.string.pdf_two_pages),
            icon = if (twoPages) R.drawable.ic_file else R.drawable.ic_book_open,
            onClick = callbacks.onToggleTwoPages,
        ).takeIf { content is ViewerContent.Pdf && wideWindow && content.pageSizes.size > 1 },
        ViewerAction(stringResource(R.string.mark_list_title), R.drawable.ic_highlighter) { markupUi.showList = true }
            .takeIf { markupState?.marks?.isNotEmpty() == true },
        markup?.takeIf { it.canWriteMarkup && placing == null }?.let { controller ->
            ViewerAction(stringResource(R.string.sign_menu), R.drawable.ic_pen_line) {
                markupUi.sign(controller, markupState?.savedSignature, pdfPage)
            }
        },
        ViewerAction(stringResource(R.string.save_copy), R.drawable.ic_save, saveCopy).takeIf { canSaveCopy },
        print?.let { ViewerAction(stringResource(R.string.viewer_print), R.drawable.ic_printer, it) },
    )
    val menu = if (file != null && canHandOff) {
        listOf(
            ViewerAction(shareLabel, R.drawable.ic_share, share),
            ViewerAction(stringResource(R.string.viewer_open_with), R.drawable.ic_open_external, openWithAnotherApp),
        ) + readingMenu + listOfNotNull(
            ViewerAction(
                label = stringResource(if (state.monospace) R.string.viewer_normal_font else R.string.viewer_monospace_font),
                icon = R.drawable.ic_type,
                onClick = callbacks.onToggleMonospace,
            ).takeIf { content is ViewerContent.Text && !content.document.isEmpty },
            ViewerAction(stringResource(R.string.viewer_file_info), R.drawable.ic_info) { showInfo = true },
        )
    } else {
        readingMenu
    }

    // A bottom panel is on show: the controls, the Mark up panel, or placing a signature.
    val panelShown = controlsVisible || placing != null || (markupOpen && !state.search.open)
    val panelEnter = fadeIn(tween(CadenMotion.STANDARD_MS, easing = CadenMotion.StandardEasing)) +
        slideInVertically(tween(CadenMotion.STANDARD_MS, easing = CadenMotion.StandardEasing)) { it / 2 }
    val panelExit = fadeOut(tween(CadenMotion.FAST_MS, easing = CadenMotion.StandardEasing)) +
        slideOutVertically(tween(CadenMotion.FAST_MS, easing = CadenMotion.StandardEasing)) { it / 2 }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        when (content) {
            ViewerContent.Loading -> DelayedSpinner(Modifier.align(Alignment.Center))
            is ViewerContent.Pdf -> {
                val search = state.search
                val pageMarks = markupState?.pageMarks
                val pageSignatures = markupState?.pageSignatures
                val movingId = placing?.existingId
                val strongFields = markupOpen && markupUi.tool == MarkupTool.FILL
                val look = remember(
                    state.darkPage, search.open, search.pdfMatches, search.current, pageMarks, pageSignatures, movingId, strongFields,
                ) {
                    PdfLook(
                        darkPage = state.darkPage,
                        matches = search.pdfMatches.takeIf { search.open },
                        currentMatch = search.current,
                        marks = pageMarks.orEmpty(),
                        // The signature being moved is drawn by its placement box instead.
                        signatures = pageSignatures.orEmpty().let { all ->
                            if (movingId == null) all else all.mapValues { (_, list) -> list.filterNot { it.id == movingId } }
                        },
                        canSign = content.markup.canWriteMarkup,
                        strongFields = strongFields,
                    )
                }
                // While marking up, a tap on the page doesn't hide the bars.
                val onPageTap = { if (!markupOpen) chromeVisible = !chromeVisible }
                val markupHooks = rememberPdfMarkupHooks(content.markup, markupUi)
                if (state.horizontal) {
                    // These panels stay up while their tool is in use, so the page keeps clear of them and the bar.
                    val docked = placing != null || (markupOpen && !state.search.open)
                    PdfPager(
                        loader = content.loader,
                        pageSizes = content.pageSizes,
                        hooks = pdfHooks,
                        look = look,
                        twoPages = twoPages,
                        chromeVisible = barVisible,
                        coveredTop = if (docked) CadenDimens.ViewerBarHeight + CadenDimens.PageGap else 0.dp,
                        coveredBottom = if (docked) bottomPanel + CadenDimens.PageGap else 0.dp,
                        onTap = onPageTap,
                        onLink = onPdfLink,
                        onCopy = onPdfCopy,
                        markup = markupHooks,
                        placement = placing,
                    )
                } else {
                    PdfPages(
                        loader = content.loader,
                        pageSizes = content.pageSizes,
                        hooks = pdfHooks,
                        look = look,
                        twoPages = twoPages,
                        chromeVisible = barVisible,
                        bottomControls = bottomPanel,
                        onTap = onPageTap,
                        onLink = onPdfLink,
                        onCopy = onPdfCopy,
                        markup = markupHooks,
                        placement = placing,
                    )
                }
            }
            is ViewerContent.PdfPassword -> PdfPasswordPrompt(
                wrong = content.wrong,
                checking = content.checking,
                onSubmit = callbacks.onSubmitPassword,
            )
            // A new generation is a fresh WebView (the old renderer was killed while in the background).
            is ViewerContent.Office -> key(content.generation) {
                when {
                    content.format.paged -> WordDocument(
                        content = content,
                        hooks = officeHooks,
                        chromeVisible = barVisible,
                        onTap = { if (!state.search.open) chromeVisible = !chromeVisible },
                    )
                    content.format == OfficeFormat.EPUB -> EpubBook(
                        content = content,
                        hooks = officeHooks,
                        dark = state.darkPage,
                        onTap = { chromeVisible = !chromeVisible },
                        // Reading on: the bars step aside.
                        onPageTurn = { chromeVisible = false },
                    )
                    else -> Spreadsheet(content = content, hooks = officeHooks)
                }
            }
            is ViewerContent.Text -> TextViewer(
                document = content.document,
                monospace = state.monospace,
                search = state.search,
                textOnly = if (content.textOnly) TextOnlyNote(openWithAnotherApp.takeIf { canHandOff }) else null,
            )
            is ViewerContent.Failed -> if (state.missingFromLibrary) {
                // Opened from Recents, Starred or a type list, but deleted or access lost since.
                ViewerMessage(
                    icon = R.drawable.ic_file_question,
                    text = stringResource(R.string.error_not_found),
                    action = MessageAction(
                        label = stringResource(R.string.viewer_remove_from_recents),
                        icon = R.drawable.ic_x,
                        onClick = callbacks.onRemoveMissing,
                    ),
                )
            } else {
                ViewerMessage(
                    icon = content.error.iconRes,
                    text = stringResource(content.error.messageRes(file?.kind)),
                    action = openWithAction.takeIf { canHandOff && content.error.offersOtherApp },
                )
            }
        }

        AnimatedVisibility(
            visible = barVisible,
            modifier = Modifier.align(Alignment.TopCenter),
            enter = fadeIn(tween(CadenMotion.STANDARD_MS, easing = CadenMotion.StandardEasing)) +
                slideInVertically(tween(CadenMotion.STANDARD_MS, easing = CadenMotion.StandardEasing)) { -it / 2 },
            exit = fadeOut(tween(CadenMotion.FAST_MS, easing = CadenMotion.StandardEasing)) +
                slideOutVertically(tween(CadenMotion.FAST_MS, easing = CadenMotion.StandardEasing)) { -it / 2 },
        ) {
            if (state.search.open) {
                ViewerSearchBar(
                    search = state.search,
                    onQueryChange = callbacks.onSearchQuery,
                    onStep = callbacks.onSearchStep,
                    onClose = callbacks.onCloseSearch,
                )
            } else {
                // While marking up the bar is back, type and name, then Save copy once there is something to save.
                ViewerTopBar(
                    title = state.title ?: untitled,
                    kind = file?.kind,
                    onBack = onBackPressed,
                    onSearch = callbacks.onOpenSearch.takeIf { state.searchable && !markupOpen },
                    star = state.libraryUri?.takeIf { !state.missingFromLibrary && !markupOpen }?.let {
                        ViewerStar(state.starred, callbacks.onToggleStar)
                    },
                    menu = if (markupOpen) emptyList() else menu,
                    onSaveCopy = saveCopy.takeIf { markupOpen && canSaveCopy },
                )
            }
        }

        if (content is ViewerContent.Pdf) {
            val controller = content.markup
            AnimatedVisibility(
                visible = controlsVisible && placing == null && !markupOpen,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = panelEnter,
                exit = panelExit,
            ) {
                PdfControls(
                    currentPage = pdfPage,
                    pageCount = content.pageSizes.size,
                    darkPage = state.darkPage,
                    onSeek = callbacks.onJumpToPage,
                    onThumbnails = { showThumbnails = true },
                    onMarkup = { markupUi.openPanel(controller, pdfPage) }.takeIf {
                        controller.canMark || controller.canWriteMarkup || controller.canFillForms
                    },
                    onToggleDark = callbacks.onToggleDark,
                    onJumpToPage = { showJump = true },
                    onShare = share.takeIf { canHandOff },
                    onContentHeight = onPanelHeight,
                )
            }
            AnimatedVisibility(
                visible = markupOpen && placing == null && !state.search.open && markupState != null,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = panelEnter,
                exit = panelExit,
            ) {
                if (markupState != null) {
                    MarkupPanel(
                        controller = controller,
                        state = markupState,
                        ui = markupUi,
                        currentPage = pdfPage,
                        pageCount = content.pageSizes.size,
                        onContentHeight = onPanelHeight,
                    )
                }
            }
            if (placing != null) {
                SignaturePlacementBar(placing, controller, Modifier.align(Alignment.BottomCenter), onContentHeight = onPanelHeight)
            }
        }

        if (book != null && isBook) {
            AnimatedVisibility(
                visible = controlsVisible,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = panelEnter,
                exit = panelExit,
            ) {
                EpubControls(
                    chapter = book.chapters.getOrNull(book.chapter)?.label,
                    progress = book.bookProgress,
                    darkPage = state.darkPage,
                    onChapters = { showContents = true },
                    onToggleDark = callbacks.onToggleDark,
                    onShare = share.takeIf { canHandOff },
                    onContentHeight = onPanelHeight,
                )
            }
        }

        CadenSnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(viewerInsets().only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .then(if (panelShown) Modifier.padding(bottom = bottomPanel) else Modifier)
                .padding(horizontal = CadenDimens.ScreenHorizontal, vertical = CadenDimens.SectionGap),
        )
    }

    linkAddress?.let { address ->
        LinkDialog(
            address = address,
            onOpen = {
                linkAddress = null
                if (!ViewerIntents.openLink(context, address.toUri())) snackbarHostState.showReplacing(scope, noLinkApp)
            },
            onDismiss = { linkAddress = null },
        )
    }
    if (showInfo && file != null) {
        FileInfoSheet(file = file, extra = contentDetail(content), onDismiss = { showInfo = false })
    }
    if (showContents && book != null && (isBook || isWord)) {
        ContentsSheet(
            title = stringResource(if (isBook) R.string.epub_chapters else R.string.viewer_contents),
            entries = remember(book.chapters) { book.chapters.map { ContentsEntry(it.label, it.level) } },
            current = book.chapter,
            emptyText = stringResource(if (isBook) R.string.epub_no_chapters else R.string.word_no_headings),
            onPick = { index ->
                showContents = false
                callbacks.onGoToChapter(index)
            },
            onDismiss = { showContents = false },
        )
    }
    if (showContents && content is ViewerContent.Pdf) {
        val outline = content.outline
        ContentsSheet(
            title = stringResource(R.string.viewer_contents),
            entries = remember(outline) {
                outline.orEmpty().map { ContentsEntry(it.title, it.level, enabled = it.page >= 0) }
            },
            // The sheet covers the pages, so where the reader is can't change while it is open.
            current = remember(outline) { outline.orEmpty().currentEntry(pdfHooks.readingPosition(), content.pageSizes) },
            emptyText = stringResource(if (outline == null) R.string.pdf_outline_reading else R.string.pdf_no_outline),
            onPick = { index ->
                showContents = false
                outline?.getOrNull(index)?.let { callbacks.onGoToPlace(it.page, it.y) }
            },
            onDismiss = { showContents = false },
        )
    }
    if (content is ViewerContent.Pdf) {
        if (showThumbnails) {
            ThumbnailsSheet(
                loader = content.loader,
                pageSizes = content.pageSizes,
                currentPage = pdfPage,
                darkPage = state.darkPage,
                onPick = { page ->
                    showThumbnails = false
                    callbacks.onJumpToPage(page)
                },
                onDismiss = { showThumbnails = false },
            )
        }
        if (markupState != null) {
            PdfMarkupDialogs(
                controller = content.markup,
                state = markupState,
                ui = markupUi,
                onCopy = onPdfCopy,
                onGoTo = callbacks.onGoToPlace,
                onSaveCopy = saveCopy,
                onLeave = callbacks.onBack,
            )
        }
        if (showJump) {
            JumpToPageDialog(
                currentPage = pdfPage,
                pageCount = content.pageSizes.size,
                onJump = { page ->
                    showJump = false
                    callbacks.onJumpToPage(page)
                },
                onDismiss = { showJump = false },
            )
        }
    }
}

/** A web or email link from a PDF: shows the address and asks before handing it to another app. */
@Composable
private fun LinkDialog(address: String, onOpen: () -> Unit, onDismiss: () -> Unit) {
    val colors = CadenTheme.colors
    CadenDialog(
        title = stringResource(R.string.pdf_link_title),
        confirmLabel = stringResource(R.string.pdf_link_open),
        dismissLabel = stringResource(R.string.action_cancel),
        onConfirm = onOpen,
        onDismiss = onDismiss,
    ) {
        Text(
            text = address,
            style = CadenTheme.type.body,
            color = colors.textPrimary,
            maxLines = LINK_ADDRESS_LINES,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(CadenDimens.LabelGap))
        Text(text = stringResource(R.string.pdf_link_body), style = CadenTheme.type.metadata, color = colors.textSecondary)
    }
}

/** A long address is cut after this many lines in the link dialog. */
private const val LINK_ADDRESS_LINES = 4

/** A saved copy is a PDF. */
private const val PDF_MIME = "application/pdf"
private const val PDF_EXTENSION = ".pdf"

/** Keeps the screen on while a file is open, when that setting is on. */
@Composable
private fun KeepScreenOnEffect(keepOn: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, keepOn) {
        view.keepScreenOn = keepOn
        onDispose { view.keepScreenOn = false }
    }
}

/** Hides the status and navigation bars while the top bar is hidden (full-screen reading). */
@Composable
private fun FullScreenEffect(fullScreen: Boolean) {
    val activity = LocalActivity.current ?: return
    val view = LocalView.current
    LaunchedEffect(fullScreen) {
        val controller = WindowCompat.getInsetsController(activity.window, view)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (fullScreen) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

/** The button under a viewer message. */
private class MessageAction(val label: String, @param:DrawableRes val icon: Int, val onClick: () -> Unit)

/** A short centred message with an optional button. Never a blank screen. */
@Composable
private fun ViewerMessage(
    @DrawableRes icon: Int,
    text: String,
    action: MessageAction?,
    modifier: Modifier = Modifier,
) {
    val colors = CadenTheme.colors
    Box(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(viewerInsets())
            .padding(top = CadenDimens.ViewerBarHeight),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = CadenDimens.ScreenHorizontal, vertical = CadenDimens.SectionGap),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                modifier = Modifier.size(CadenDimens.MessageIcon),
                tint = colors.textSecondary,
            )
            Spacer(Modifier.height(CadenDimens.MessageGap))
            Text(
                text = text,
                style = CadenTheme.type.body,
                color = colors.textPrimary,
                textAlign = TextAlign.Center,
            )
            if (action != null) {
                Spacer(Modifier.height(CadenDimens.SectionGap))
                CadenButton(text = action.label, onClick = action.onClick, icon = action.icon)
            }
        }
    }
}

/** Pages, sheets or lines, for File info. */
private fun contentDetail(content: ViewerContent): Pair<Int, String>? = when (content) {
    is ViewerContent.Pdf -> R.string.info_pages to content.pageSizes.size.toString()
    is ViewerContent.Office -> when {
        !content.ready -> null
        content.format == OfficeFormat.EPUB -> R.string.info_chapters to content.chapters.size.toString()
        content.pageCount != null ->
            (if (content.format == OfficeFormat.PPTX) R.string.info_slides else R.string.info_pages) to content.pageCount.toString()
        content.format.sheet -> R.string.info_sheets to content.sheets.size.toString()
        else -> null
    }
    is ViewerContent.Text -> R.string.info_lines to content.document.lineCount.toString()
    else -> null
}

/** A spinner that only appears if opening is slow (a cloud file downloading, say). */
@Composable
internal fun DelayedSpinner(modifier: Modifier = Modifier) {
    val colors = CadenTheme.colors
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(CadenMotion.SPINNER_DELAY_MS)
        show = true
    }
    val description = stringResource(R.string.viewer_loading)
    if (show) {
        CircularProgressIndicator(
            modifier = modifier
                .size(CadenDimens.Spinner)
                .semantics { contentDescription = description },
            color = colors.accent,
            trackColor = colors.surface,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FileInfoSheet(file: OpenedFile, extra: Pair<Int, String>?, onDismiss: () -> Unit) {
    val colors = CadenTheme.colors
    val context = LocalContext.current
    val unknown = stringResource(R.string.info_unknown)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        contentColor = colors.textPrimary,
        dragHandle = { BottomSheetDefaults.DragHandle(color = colors.borderDashed) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CadenDimens.ScreenHorizontal)
                .padding(bottom = CadenDimens.SheetBottomPadding),
            verticalArrangement = Arrangement.spacedBy(CadenDimens.MessageGap),
        ) {
            SectionLabel(stringResource(R.string.viewer_file_info))
            InfoRow(R.string.info_name, file.displayName.ifBlank { unknown })
            InfoRow(
                R.string.info_type,
                file.kind?.let { stringResource(it.typeNameRes) } ?: file.mimeType ?: unknown,
            )
            InfoRow(R.string.info_size, file.sizeBytes?.let { Formatter.formatFileSize(context, it) } ?: unknown)
            if (extra != null) InfoRow(extra.first, extra.second)
        }
    }
}

@Composable
private fun InfoRow(@StringRes label: Int, value: String) {
    val colors = CadenTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
    ) {
        Text(text = stringResource(label), style = CadenTheme.type.metadata, color = colors.textSecondary)
        Text(text = value, style = CadenTheme.type.body, color = colors.textPrimary)
    }
}

/**
 * Whether the window has room for two PDF pages side by side: landscape, or at least 600 dp wide. Follows
 * rotation, split screen and folding.
 */
@Composable
private fun rememberWideWindow(): Boolean {
    val size = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    return remember(size, density) {
        size.width > size.height || with(density) { size.width.toDp() } >= CadenDimens.TwoPagesMinWidth
    }
}

/**
 * The outline entry being read at [position] (the top of the screen): the furthest one that starts above
 * the top quarter of a page from there, the later one when two start at the same spot. -1 before the first.
 */
private fun List<PdfOutlineEntry>.currentEntry(position: ReadingPosition, pageSizes: List<PageSize>): Int {
    val reading = position.page + position.offsetFraction + CURRENT_ENTRY_LOOKAHEAD
    var best = -1
    var bestAt = -1f
    for (i in indices) {
        val entry = this[i]
        if (entry.page !in pageSizes.indices) continue
        val height = pageSizes[entry.page].height
        val at = entry.page + if (entry.y != null && height > 0) (entry.y / height).coerceIn(0f, 1f) else 0f
        if (at <= reading && at >= bestAt) {
            best = i
            bestAt = at
        }
    }
    return best
}

/** How far down the screen (in pages) a heading still counts as the one being read. */
private const val CURRENT_ENTRY_LOOKAHEAD = 0.25f
