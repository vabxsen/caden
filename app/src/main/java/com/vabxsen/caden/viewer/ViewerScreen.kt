package com.vabxsen.caden.viewer

import android.content.ContentResolver
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vabxsen.caden.R
import com.vabxsen.caden.data.files.OpenedFile
import com.vabxsen.caden.ui.components.CadenButton
import com.vabxsen.caden.ui.components.CadenSnackbarHost
import com.vabxsen.caden.ui.components.SectionLabel
import com.vabxsen.caden.ui.components.showReplacing
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenMotion
import com.vabxsen.caden.ui.theme.CadenTheme
import com.vabxsen.caden.viewer.office.ChaptersSheet
import com.vabxsen.caden.viewer.office.EpubBook
import com.vabxsen.caden.viewer.office.EpubControls
import com.vabxsen.caden.viewer.office.OfficeFormat
import com.vabxsen.caden.viewer.office.OfficeHooks
import com.vabxsen.caden.viewer.office.Spreadsheet
import com.vabxsen.caden.viewer.office.WordDocument
import com.vabxsen.caden.viewer.pdf.JumpToPageDialog
import com.vabxsen.caden.viewer.pdf.PdfControls
import com.vabxsen.caden.viewer.pdf.PdfControlsHeight
import com.vabxsen.caden.viewer.pdf.PdfHooks
import com.vabxsen.caden.viewer.pdf.PdfLook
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
    LaunchedEffect(notices) {
        notices.collect { notice ->
            when (notice) {
                ViewerNotice.TOO_LARGE_FOR_RECENTS -> snackbarHostState.showReplacing(scope, tooLargeMessage)
            }
        }
    }
    var chromeVisible by rememberSaveable { mutableStateOf(true) }
    var showInfo by rememberSaveable { mutableStateOf(false) }
    var showThumbnails by rememberSaveable { mutableStateOf(false) }
    var showJump by rememberSaveable { mutableStateOf(false) }
    var showChapters by rememberSaveable { mutableStateOf(false) }

    val file = state.file
    val content = state.content
    val book = content as? ViewerContent.Office
    val isBook = book?.format == OfficeFormat.EPUB
    // Tapping hides the bar only while reading pages (PDF, Word, PowerPoint and books); search always keeps it.
    val pagedDocument = content is ViewerContent.Pdf || book?.format?.paged == true || isBook
    val barVisible = chromeVisible || !pagedDocument || state.search.open
    // The PDF and book controls come and go with the top bar, and make way for the search bar.
    val controlsVisible = (content is ViewerContent.Pdf || (isBook && book.ready)) && barVisible && !state.search.open
    FullScreenEffect(fullScreen = !barVisible)
    KeepScreenOnEffect(state.keepScreenOn)
    BackHandler(enabled = state.search.open, onBack = callbacks.onCloseSearch)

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
    val openWithAction = MessageAction(stringResource(R.string.viewer_open_with), R.drawable.ic_open_external, openWithAnotherApp)
    val menu = if (file != null && canHandOff) {
        listOf(
            ViewerAction(shareLabel, R.drawable.ic_share, share),
            ViewerAction(stringResource(R.string.viewer_open_with), R.drawable.ic_open_external, openWithAnotherApp),
        ) + listOfNotNull(
            ViewerAction(
                label = stringResource(if (state.monospace) R.string.viewer_normal_font else R.string.viewer_monospace_font),
                icon = R.drawable.ic_type,
                onClick = callbacks.onToggleMonospace,
            ).takeIf { content is ViewerContent.Text && !content.document.isEmpty },
            ViewerAction(stringResource(R.string.viewer_file_info), R.drawable.ic_info) { showInfo = true },
        )
    } else {
        emptyList()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        when (content) {
            ViewerContent.Loading -> DelayedSpinner(Modifier.align(Alignment.Center))
            is ViewerContent.Pdf -> {
                val search = state.search
                val look = remember(state.darkPage, search.open, search.pdfMatches, search.current) {
                    PdfLook(
                        darkPage = state.darkPage,
                        matches = search.pdfMatches.takeIf { search.open },
                        currentMatch = search.current,
                    )
                }
                if (state.horizontal) {
                    PdfPager(
                        loader = content.loader,
                        pageSizes = content.pageSizes,
                        hooks = pdfHooks,
                        look = look,
                        chromeVisible = barVisible,
                        onTap = { chromeVisible = !chromeVisible },
                    )
                } else {
                    PdfPages(
                        loader = content.loader,
                        pageSizes = content.pageSizes,
                        hooks = pdfHooks,
                        look = look,
                        chromeVisible = barVisible,
                        bottomControls = PdfControlsHeight,
                        onTap = { chromeVisible = !chromeVisible },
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
                ViewerTopBar(
                    title = state.title ?: stringResource(R.string.viewer_untitled),
                    onBack = callbacks.onBack,
                    onSearch = callbacks.onOpenSearch.takeIf { state.searchable },
                    star = state.libraryUri?.takeIf { !state.missingFromLibrary }?.let {
                        ViewerStar(state.starred, callbacks.onToggleStar)
                    },
                    menu = menu,
                )
            }
        }

        if (content is ViewerContent.Pdf) {
            AnimatedVisibility(
                visible = controlsVisible,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = fadeIn(tween(CadenMotion.STANDARD_MS, easing = CadenMotion.StandardEasing)) +
                    slideInVertically(tween(CadenMotion.STANDARD_MS, easing = CadenMotion.StandardEasing)) { it / 2 },
                exit = fadeOut(tween(CadenMotion.FAST_MS, easing = CadenMotion.StandardEasing)) +
                    slideOutVertically(tween(CadenMotion.FAST_MS, easing = CadenMotion.StandardEasing)) { it / 2 },
            ) {
                PdfControls(
                    currentPage = pdfPage,
                    pageCount = content.pageSizes.size,
                    darkPage = state.darkPage,
                    onSeek = callbacks.onJumpToPage,
                    onThumbnails = { showThumbnails = true },
                    onToggleDark = callbacks.onToggleDark,
                    onJumpToPage = { showJump = true },
                    onShare = share.takeIf { canHandOff },
                )
            }
        }

        if (book != null && isBook) {
            AnimatedVisibility(
                visible = controlsVisible,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = fadeIn(tween(CadenMotion.STANDARD_MS, easing = CadenMotion.StandardEasing)) +
                    slideInVertically(tween(CadenMotion.STANDARD_MS, easing = CadenMotion.StandardEasing)) { it / 2 },
                exit = fadeOut(tween(CadenMotion.FAST_MS, easing = CadenMotion.StandardEasing)) +
                    slideOutVertically(tween(CadenMotion.FAST_MS, easing = CadenMotion.StandardEasing)) { it / 2 },
            ) {
                EpubControls(
                    chapter = book.chapters.getOrNull(book.chapter)?.label,
                    progress = book.bookProgress,
                    darkPage = state.darkPage,
                    onChapters = { showChapters = true },
                    onToggleDark = callbacks.onToggleDark,
                    onShare = share.takeIf { canHandOff },
                )
            }
        }

        CadenSnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(viewerInsets().only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .then(if (controlsVisible) Modifier.padding(bottom = PdfControlsHeight) else Modifier)
                .padding(horizontal = CadenDimens.ScreenHorizontal, vertical = CadenDimens.SectionGap),
        )
    }

    if (showInfo && file != null) {
        FileInfoSheet(file = file, extra = contentDetail(content), onDismiss = { showInfo = false })
    }
    if (showChapters && book != null && isBook) {
        ChaptersSheet(
            chapters = book.chapters,
            current = book.chapter,
            onPick = { index ->
                showChapters = false
                callbacks.onGoToChapter(index)
            },
            onDismiss = { showChapters = false },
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
