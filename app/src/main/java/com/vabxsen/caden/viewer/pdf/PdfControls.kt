package com.vabxsen.caden.viewer.pdf

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.vabxsen.caden.R
import com.vabxsen.caden.ui.components.CadenButton
import com.vabxsen.caden.ui.components.CadenDialog
import com.vabxsen.caden.ui.components.CadenIconButton
import com.vabxsen.caden.ui.components.CadenTextField
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenShapes
import com.vabxsen.caden.ui.theme.CadenTheme
import com.vabxsen.caden.viewer.viewerInsets
import kotlin.math.roundToInt

/** Height of [PdfControls] above the system navigation bar. */
val PdfControlsHeight = CadenDimens.ControlsVerticalPadding * 2 + CadenDimens.MinTouchTarget * 2 + CadenDimens.ControlsGap

/**
 * The PDF viewer's bottom controls: a page slider with the first and last page numbers at either end, then
 * Thumbnails, Dark page, Jump to page and Share. [onShare] is null when the file can't be shared.
 */
@Composable
internal fun PdfControls(
    currentPage: Int,
    pageCount: Int,
    darkPage: Boolean,
    onSeek: (Int) -> Unit,
    onThumbnails: () -> Unit,
    onToggleDark: () -> Unit,
    onJumpToPage: () -> Unit,
    onShare: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = CadenTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.background)
            .windowInsetsPadding(viewerInsets().only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            .padding(horizontal = CadenDimens.ScreenHorizontal, vertical = CadenDimens.ControlsVerticalPadding),
        verticalArrangement = Arrangement.spacedBy(CadenDimens.ControlsGap),
    ) {
        if (pageCount > 1) PageSlider(currentPage, pageCount, onSeek)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CadenIconButton(
                icon = R.drawable.ic_layout_grid,
                contentDescription = stringResource(R.string.pdf_thumbnails),
                onClick = onThumbnails,
            )
            CadenIconButton(
                icon = R.drawable.ic_moon,
                contentDescription = stringResource(if (darkPage) R.string.pdf_dark_page_off else R.string.pdf_dark_page_on),
                onClick = onToggleDark,
                tint = if (darkPage) colors.accent else colors.textPrimary,
            )
            CadenIconButton(
                icon = R.drawable.ic_hash,
                contentDescription = stringResource(R.string.pdf_jump_to_page),
                onClick = onJumpToPage,
            )
            if (onShare != null) {
                CadenIconButton(
                    icon = R.drawable.ic_share,
                    contentDescription = stringResource(R.string.viewer_share),
                    onClick = onShare,
                )
            }
        }
    }
}

/** The orange page slider. Dragging it moves through the document as it goes. */
@Composable
private fun PageSlider(currentPage: Int, pageCount: Int, onSeek: (Int) -> Unit) {
    val colors = CadenTheme.colors
    var dragValue by remember { mutableStateOf<Float?>(null) }
    val shownPage = dragValue?.roundToInt() ?: currentPage
    val sliderState = remember(pageCount) { SliderState(0f, 0, 0f..(pageCount - 1).toFloat()) }
    // With onValueChange set, the slider leaves its value to us: follow the drag, else the page on screen.
    SideEffect { sliderState.value = dragValue ?: currentPage.toFloat() }
    val state = stringResource(R.string.viewer_page_description, shownPage + 1, pageCount)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = CadenDimens.MinTouchTarget),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PageNumber("1")
        Slider(
            state = sliderState,
            onValueChange = { value ->
                val page = value.roundToInt()
                if (page != (dragValue?.roundToInt() ?: currentPage)) onSeek(page)
                dragValue = value
                sliderState.value = value
            },
            onValueChangeFinished = { dragValue = null },
            colors = SliderDefaults.colors(
                thumbColor = colors.pdf,
                activeTrackColor = colors.pdf,
                inactiveTrackColor = colors.border,
                activeTickColor = colors.pdf,
                inactiveTickColor = colors.border,
            ),
            modifier = Modifier
                .weight(1f)
                .semantics {
                    stateDescription = state
                },
        )
        PageNumber(pageCount.toString())
    }
}

@Composable
private fun PageNumber(text: String) {
    Text(
        text = text,
        style = CadenTheme.type.pageNumber,
        color = CadenTheme.colors.textSecondary,
        textAlign = TextAlign.Center,
        maxLines = 1,
        modifier = Modifier.widthIn(min = CadenDimens.SliderPageLabelWidth),
    )
}

/** "Go to page": a number field; Go is enabled for a page that exists. [onJump] gets a 0-based page. */
@Composable
internal fun JumpToPageDialog(currentPage: Int, pageCount: Int, onJump: (Int) -> Unit, onDismiss: () -> Unit) {
    val field = rememberTextFieldState()
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    val page = field.text.toString().trim().toIntOrNull()?.takeIf { it in 1..pageCount }
    val go = { if (page != null) onJump(page - 1) }
    CadenDialog(
        title = stringResource(R.string.pdf_jump_to_page),
        confirmLabel = stringResource(R.string.pdf_jump_go),
        dismissLabel = stringResource(R.string.action_cancel),
        onConfirm = go,
        onDismiss = onDismiss,
        confirmEnabled = page != null,
    ) {
        CadenTextField(
            state = field,
            hint = (currentPage + 1).toString(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
            onKeyboardAction = { go() },
            modifier = Modifier.focusRequester(focusRequester),
        )
        Spacer(Modifier.height(CadenDimens.LabelGap))
        Text(
            text = stringResource(R.string.pdf_jump_range, pageCount),
            style = CadenTheme.type.metadata,
            color = CadenTheme.colors.textSecondary,
        )
    }
}

/**
 * Thumbnails: a 3-column grid of small page renders (their own low-res cache). The current page has an
 * orange outline. Tapping one jumps to it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ThumbnailsSheet(
    loader: PdfPageLoader,
    pageSizes: List<PageSize>,
    currentPage: Int,
    darkPage: Boolean,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = CadenTheme.colors
    val density = LocalDensity.current
    // The sheet is `surface`, so dark thumbnails use the darker `background` as paper to stand out from it.
    val filter = remember(darkPage, colors) {
        if (darkPage) darkPageFilter(paper = colors.darkPage.background, ink = colors.darkPage.textPrimary) else null
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        contentColor = colors.textPrimary,
        dragHandle = { BottomSheetDefaults.DragHandle(color = colors.borderDashed) },
    ) {
        Text(
            text = stringResource(R.string.pdf_thumbnails),
            style = CadenTheme.type.fileName,
            color = colors.textPrimary,
            modifier = Modifier
                .padding(horizontal = CadenDimens.ScreenHorizontal)
                .padding(bottom = CadenDimens.LabelGap * 2),
        )
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = THUMBNAIL_COLUMNS
            val cellWidthPx = with(density) {
                ((maxWidth - CadenDimens.ScreenHorizontal * 2 - CadenDimens.ThumbnailGap * (columns - 1)) / columns).roundToPx()
            }
            // Open with the current page's row near the top.
            val gridState = rememberLazyGridState(
                initialFirstVisibleItemIndex = ((currentPage / columns - 1).coerceAtLeast(0)) * columns,
            )
            val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                state = gridState,
                contentPadding = PaddingValues(
                    start = CadenDimens.ScreenHorizontal,
                    end = CadenDimens.ScreenHorizontal,
                    bottom = CadenDimens.SheetBottomPadding + bottom,
                ),
                horizontalArrangement = Arrangement.spacedBy(CadenDimens.ThumbnailGap),
                verticalArrangement = Arrangement.spacedBy(CadenDimens.ThumbnailGap),
                modifier = Modifier.fillMaxWidth(),
            ) {
                items(count = pageSizes.size, key = { it }) { index ->
                    Thumbnail(
                        loader = loader,
                        index = index,
                        pageCount = pageSizes.size,
                        size = pageSizes[index],
                        widthPx = cellWidthPx,
                        filter = filter,
                        current = index == currentPage,
                        onClick = { onPick(index) },
                    )
                }
            }
        }
    }
}

@Composable
private fun Thumbnail(
    loader: PdfPageLoader,
    index: Int,
    pageCount: Int,
    size: PageSize,
    widthPx: Int,
    filter: ColorFilter?,
    current: Boolean,
    onClick: () -> Unit,
) {
    val colors = CadenTheme.colors
    val bitmap by produceState<Bitmap?>(null, loader, index, widthPx) { value = loader.thumbnail(index, widthPx) }
    val image = remember(bitmap) { bitmap?.asImageBitmap() }
    val description = stringResource(R.string.viewer_page_description, index + 1, pageCount)
    Column(
        modifier = Modifier
            .clip(CadenShapes.Thumbnail)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = description
                selected = current
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(size.aspectRatio)
                .clip(CadenShapes.Thumbnail)
                .then(
                    if (current) {
                        Modifier.border(CadenDimens.ThumbnailOutline, colors.accent, CadenShapes.Thumbnail)
                    } else {
                        Modifier
                    },
                )
                .drawBehind {
                    val shown = image
                    if (shown == null) {
                        drawRect(colors.border)
                    } else {
                        drawImage(
                            image = shown,
                            dstOffset = IntOffset.Zero,
                            dstSize = IntSize(this.size.width.roundToInt(), this.size.height.roundToInt()),
                            colorFilter = filter,
                        )
                    }
                },
        )
        Spacer(Modifier.height(CadenDimens.ThumbnailLabelGap))
        Text(
            text = (index + 1).toString(),
            style = CadenTheme.type.pageNumber,
            color = if (current) colors.accent else colors.textSecondary,
            maxLines = 1,
        )
    }
}

/**
 * A password-protected PDF on a device that can open one: a password field and Open. [wrong] after a
 * password that didn't work. The password is never saved, not even across rotation.
 */
@Composable
internal fun PdfPasswordPrompt(wrong: Boolean, checking: Boolean, onSubmit: (String) -> Unit, modifier: Modifier = Modifier) {
    val colors = CadenTheme.colors
    // Not rememberTextFieldState: that would put the password in the saved instance state.
    val field = remember { TextFieldState() }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    val submit = { if (!checking && field.text.isNotEmpty()) onSubmit(field.text.toString()) }
    Box(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(viewerInsets())
            .padding(top = CadenDimens.ViewerBarHeight)
            .imePadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = CadenDimens.DialogMaxWidth)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = CadenDimens.ScreenHorizontal, vertical = CadenDimens.SectionGap),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_lock),
                contentDescription = null,
                modifier = Modifier.size(CadenDimens.MessageIcon),
                tint = colors.textSecondary,
            )
            Spacer(Modifier.height(CadenDimens.MessageGap))
            Text(
                text = stringResource(R.string.pdf_password_title),
                style = CadenTheme.type.body,
                color = colors.textPrimary,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(CadenDimens.SectionGap))
            CadenTextField(
                state = field,
                hint = stringResource(R.string.pdf_password_hint),
                secure = true,
                error = wrong,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                onKeyboardAction = { submit() },
                modifier = Modifier.focusRequester(focusRequester),
            )
            if (wrong) {
                Spacer(Modifier.height(CadenDimens.LabelGap))
                Text(
                    text = stringResource(R.string.pdf_password_wrong),
                    style = CadenTheme.type.metadata,
                    color = colors.accent,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(CadenDimens.SectionGap))
            CadenButton(text = stringResource(R.string.pdf_password_open), icon = R.drawable.ic_lock, onClick = submit)
        }
    }
}

private const val THUMBNAIL_COLUMNS = 3
