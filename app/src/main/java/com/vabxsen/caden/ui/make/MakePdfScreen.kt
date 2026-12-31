package com.vabxsen.caden.ui.make

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.zIndex
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vabxsen.caden.R
import com.vabxsen.caden.data.make.DraftPage
import com.vabxsen.caden.ui.components.CadenDialog
import com.vabxsen.caden.ui.components.CadenSnackbarHost
import com.vabxsen.caden.ui.components.EmptyLine
import com.vabxsen.caden.ui.components.ScreenHeader
import com.vabxsen.caden.ui.components.showReplacing
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenMotion
import com.vabxsen.caden.ui.theme.CadenShapes
import com.vabxsen.caden.ui.theme.CadenTheme
import com.vabxsen.caden.viewer.PanelButton
import com.vabxsen.caden.viewer.PanelTileSpec
import com.vabxsen.caden.viewer.PanelTiles
import com.vabxsen.caden.viewer.ViewerPanel
import com.vabxsen.caden.viewer.rememberShortWindow
import java.time.LocalDate

private const val PDF_MIME = "application/pdf"

/**
 * "Make a PDF": opens the photo picker or the camera, then shows the pages in a grid to put in order, edit and save.
 * [onSaved] gets the new PDF, [onClose] leaves without one.
 */
@Composable
fun MakePdfScreen(
    onClose: () -> Unit,
    onSaved: (Uri) -> Unit,
    viewModel: MakePdfViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    val show: (Int) -> Unit = { snackbar.showReplacing(scope, resources.getString(it)) }
    var askDiscard by rememberSaveable { mutableStateOf(false) }

    val leave: () -> Unit = {
        viewModel.discard()
        onClose()
    }
    // Going back from the first picker or camera without a picture goes back to where the user came from.
    val leaveIfEmpty: () -> Unit = { if (viewModel.state.value.pages.isEmpty()) leave() }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(MakePdfViewModel.MAX_PICK),
    ) { uris -> if (uris.isEmpty()) leaveIfEmpty() else viewModel.addPhotos(uris) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        viewModel.onCameraResult(taken)
        if (!taken) leaveIfEmpty()
    }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(PDF_MIME)) { uri ->
        if (uri != null) viewModel.save(uri)
    }

    val addPhotos: () -> Unit = {
        if (viewModel.hasRoom()) {
            try {
                picker.launch(
                    PickVisualMediaRequest(
                        mediaType = ActivityResultContracts.PickVisualMedia.ImageOnly,
                        isOrderedSelection = true,
                    ),
                )
            } catch (_: ActivityNotFoundException) {
                show(R.string.picker_missing)
            }
        }
    }
    val takePhoto: () -> Unit = {
        if (viewModel.hasRoom()) {
            viewModel.prepareCamera { uri ->
                try {
                    camera.launch(uri)
                } catch (_: ActivityNotFoundException) {
                    viewModel.onCameraResult(taken = false)
                    show(R.string.make_no_camera)
                } catch (_: SecurityException) {
                    // A camera app that wants more than Caden may give it.
                    viewModel.onCameraResult(taken = false)
                    show(R.string.make_no_camera)
                }
            }
        }
    }
    val save: () -> Unit = {
        try {
            saver.launch(resources.getString(R.string.make_file_name, LocalDate.now().toString()))
        } catch (_: ActivityNotFoundException) {
            show(R.string.make_save_failed)
        }
    }

    LaunchedEffect(viewModel) {
        if (viewModel.takeFirstOpen()) {
            if (viewModel.startWithCamera) takePhoto() else addPhotos()
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is MakePdfEvent.Unreadable -> snackbar.showReplacing(
                    scope,
                    resources.getQuantityString(R.plurals.make_unreadable, event.count, event.count),
                )
                MakePdfEvent.LimitReached -> snackbar.showReplacing(
                    scope,
                    resources.getString(R.string.make_limit, MakePdfViewModel.MAX_PAGES),
                )
                MakePdfEvent.StorageFull -> show(R.string.make_storage_full)
                MakePdfEvent.SaveFailed -> show(R.string.make_save_failed)
                is MakePdfEvent.Saved -> {
                    viewModel.discard()
                    onSaved(event.uri)
                }
            }
        }
    }

    val previews = remember(viewModel) { PagePreviews(viewModel::cachedPreview, viewModel::preview) }
    val work = state.work
    val back: () -> Unit = {
        when {
            work?.kind == Work.Kind.SAVING -> viewModel.cancelSaving()
            work != null || state.pages.isNotEmpty() -> askDiscard = true
            else -> leave()
        }
    }
    val remove: (DraftPage) -> Unit = { page ->
        val index = state.pages.indexOf(page)
        viewModel.remove(page.file)
        snackbar.showReplacing(scope, resources.getString(R.string.make_removed), resources.getString(R.string.markup_undo)) {
            viewModel.putBack(page, index)
        }
    }
    BackHandler(onBack = back)

    // Measured from the panel, so messages show just above it.
    var panelHeight by remember { mutableStateOf(CadenDimens.PanelTileHeight) }
    val editing = state.editing?.takeIf { file -> state.pages.any { it.file == file } }
    Box(
        Modifier
            .fillMaxSize()
            .background(CadenTheme.colors.background),
    ) {
        Crossfade(
            targetState = editing,
            animationSpec = tween(CadenMotion.STANDARD_MS, easing = CadenMotion.StandardEasing),
            label = "make pdf",
        ) { file ->
            val index = state.pages.indexOfFirst { it.file == file }
            if (file == null) {
                Column(Modifier.fillMaxSize()) {
                    PagesGrid(
                        pages = state.pages,
                        loading = work != null,
                        previews = previews,
                        enabled = work?.kind != Work.Kind.SAVING,
                        onBack = back,
                        onOpen = { viewModel.edit(it.file) },
                        onMove = viewModel::move,
                        modifier = Modifier.weight(1f),
                    )
                    MakePanel(
                        work = work,
                        canSave = state.pages.isNotEmpty(),
                        onAddPhotos = addPhotos,
                        onTakePhoto = takePhoto,
                        onSave = save,
                        onCancelSaving = viewModel::cancelSaving,
                        onHeight = { panelHeight = it },
                    )
                }
            } else if (index >= 0) {
                EditPageScreen(
                    page = state.pages[index],
                    number = index + 1,
                    count = state.pages.size,
                    previews = previews,
                    onTurn = { viewModel.turn(file) },
                    onCrop = { viewModel.crop(file, it) },
                    onMove = { by -> viewModel.move(index, index + by) },
                    onRemove = { remove(state.pages[index]) },
                    onDone = { viewModel.edit(null) },
                    onPanelHeight = { panelHeight = it },
                )
            }
        }
        CadenSnackbarHost(
            hostState = snackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .padding(horizontal = CadenDimens.ScreenHorizontal)
                .padding(bottom = panelHeight + CadenDimens.SnackbarGap),
        )
    }
    if (askDiscard) {
        CadenDialog(
            title = stringResource(R.string.make_discard_title),
            confirmLabel = stringResource(R.string.leave_discard),
            dismissLabel = stringResource(R.string.make_discard_keep),
            onConfirm = {
                askDiscard = false
                leave()
            },
            onDismiss = { askDiscard = false },
        ) {
            Text(
                text = stringResource(R.string.make_discard_body),
                style = CadenTheme.type.body,
                color = CadenTheme.colors.textSecondary,
            )
        }
    }
}

/** The pages in order. Press and hold one to drag it elsewhere; tap one to edit it. */
@Composable
private fun PagesGrid(
    pages: List<DraftPage>,
    loading: Boolean,
    previews: PagePreviews,
    enabled: Boolean,
    onBack: () -> Unit,
    onOpen: (DraftPage) -> Unit,
    onMove: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val grid = rememberLazyGridState()
    val haptics = LocalHapticFeedback.current
    val scrollStep = with(LocalDensity.current) { CadenDimens.MakeDragScrollStep.toPx() }
    val reorder = rememberReorderState(grid, scrollStep, onMove)
    Column(
        modifier = modifier
            .statusBarsPadding()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .padding(horizontal = CadenDimens.ScreenHorizontal)
            .padding(top = CadenDimens.ScreenTop),
    ) {
        ScreenHeader(title = stringResource(R.string.make_title), onBack = onBack)
        Spacer(Modifier.height(CadenDimens.LabelGap))
        if (pages.isEmpty()) {
            if (!loading) EmptyLine(stringResource(R.string.make_empty))
        } else {
            Text(
                text = stringResource(if (pages.size > 1) R.string.make_hint else R.string.make_hint_one),
                style = CadenTheme.type.metadata,
                color = CadenTheme.colors.textSecondary,
            )
        }
        Spacer(Modifier.height(CadenDimens.LabelGap))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(CadenDimens.MakePageMinWidth),
            state = grid,
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (enabled) {
                        Modifier.reorderable(reorder) { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
                    } else {
                        Modifier
                    },
                ),
            contentPadding = PaddingValues(vertical = CadenDimens.LabelGap),
            horizontalArrangement = Arrangement.spacedBy(CadenDimens.GridColumnGap),
            verticalArrangement = Arrangement.spacedBy(CadenDimens.GridRowGap),
        ) {
            itemsIndexed(pages, key = { _, page -> page.file }) { index, page ->
                val dragged = reorder.dragged == page.file
                PageCell(
                    page = page,
                    number = index + 1,
                    count = pages.size,
                    previews = previews,
                    onOpen = { if (enabled) onOpen(page) },
                    onMove = { by -> onMove(index, index + by) },
                    modifier = if (dragged) {
                        Modifier
                            .zIndex(1f)
                            .graphicsLayer {
                                translationX = reorder.shift.x
                                translationY = reorder.shift.y
                                scaleX = CadenMotion.LIFTED_SCALE
                                scaleY = CadenMotion.LIFTED_SCALE
                            }
                    } else {
                        Modifier.animateItem()
                    },
                )
            }
        }
    }
}

/** One page in the grid: the paper in an upright A4 space, and its number. */
@Composable
private fun PageCell(
    page: DraftPage,
    number: Int,
    count: Int,
    previews: PagePreviews,
    onOpen: () -> Unit,
    onMove: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(R.string.make_page_of, number, count)
    val earlier = stringResource(R.string.make_move_earlier)
    val later = stringResource(R.string.make_move_later)
    val actions = buildList {
        fun action(label: String, by: Int) = CustomAccessibilityAction(label) {
            onMove(by)
            true
        }
        if (number > 1) add(action(earlier, -1))
        if (number < count) add(action(later, 1))
    }
    Column(
        modifier = modifier
            .clip(CadenShapes.Thumbnail)
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.make_edit), onClick = onOpen)
            .semantics(mergeDescendants = true) {
                contentDescription = description
                customActions = actions
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(CadenDimens.A4_RATIO)
                .padding(CadenDimens.CardElevation),
            contentAlignment = Alignment.Center,
        ) {
            PageSheet(page, rememberPagePicture(page, previews, CELL_PIXELS))
        }
        Text(
            text = number.toString(),
            style = CadenTheme.type.pageNumber,
            color = CadenTheme.colors.textSecondary,
            modifier = Modifier
                .padding(top = CadenDimens.ThumbnailLabelGap)
                // The cell's own description has the number.
                .clearAndSetSemantics { },
        )
    }
}

/** Add photos, Take photo and Save PDF, or how far adding or saving has got. */
@Composable
private fun MakePanel(
    work: Work?,
    canSave: Boolean,
    onAddPhotos: () -> Unit,
    onTakePhoto: () -> Unit,
    onSave: () -> Unit,
    onCancelSaving: () -> Unit,
    onHeight: (Dp) -> Unit,
) {
    val short = rememberShortWindow()
    ViewerPanel(
        onContentHeight = onHeight,
        verticalPadding = if (short) CadenDimens.PanelCompactPadding else CadenDimens.PanelVerticalPadding,
    ) {
        if (work != null) {
            WorkProgress(work)
            if (work.kind == Work.Kind.SAVING) {
                PanelButton(stringResource(R.string.action_cancel), onCancelSaving, Modifier.fillMaxWidth())
            }
            return@ViewerPanel
        }
        val tiles = listOf(
            PanelTileSpec(R.drawable.ic_image, stringResource(R.string.make_add_photos), onAddPhotos),
            PanelTileSpec(R.drawable.ic_camera, stringResource(R.string.make_take_photo), onTakePhoto),
        )
        val saveLabel = stringResource(R.string.make_save)
        if (short && canSave) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(CadenDimens.PanelGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PanelTiles(tiles, Modifier.weight(1f))
                PanelButton(saveLabel, onSave, Modifier.weight(1f), ink = true)
            }
        } else {
            PanelTiles(tiles)
            if (canSave) PanelButton(saveLabel, onSave, Modifier.fillMaxWidth(), ink = true)
        }
    }
}

@Composable
private fun WorkProgress(work: Work) {
    val colors = CadenTheme.colors
    val total = work.total.coerceAtLeast(1)
    // Counts the one being worked on, so it starts at 1 and ends at the total.
    val current = (work.done + 1).coerceAtMost(total)
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(CadenDimens.PanelGap),
    ) {
        Text(
            text = stringResource(
                if (work.kind == Work.Kind.ADDING) R.string.make_adding else R.string.make_saving,
                current,
                total,
            ),
            style = CadenTheme.type.body,
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        LinearProgressIndicator(
            progress = { work.done.toFloat() / total },
            modifier = Modifier
                .fillMaxWidth()
                .height(CadenDimens.ProgressBarHeight),
            color = colors.accent,
            trackColor = colors.border,
            strokeCap = StrokeCap.Round,
            drawStopIndicator = {},
        )
    }
}

/** How large the grid's pictures are read. */
private const val CELL_PIXELS = 480
