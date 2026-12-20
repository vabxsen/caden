package com.vabxsen.caden.viewer.pdf

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.zIndex
import com.vabxsen.caden.R
import com.vabxsen.caden.data.db.MarkColor
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenMotion
import com.vabxsen.caden.ui.theme.CadenTheme
import com.vabxsen.caden.viewer.PagePill
import com.vabxsen.caden.viewer.ReadingPosition
import com.vabxsen.caden.viewer.viewerInsets
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** What the PDF views need from the view model. */
class PdfHooks(
    /** Where to start; read once, when the view is first laid out. */
    val readingPosition: () -> ReadingPosition,
    /** The zoom and sideways position to start at (vertical mode). */
    val initialZoom: () -> Pair<Float, Float>,
    val jumps: Flow<PdfJump>,
    /** The page under the middle of the screen changed. */
    val onPageChanged: (Int) -> Unit,
    /** The scroll position changed (to restore it after rotation). */
    val onPositionChanged: (ReadingPosition) -> Unit,
    /** Zooming or panning settled: the zoom and how far across the page the view is (0 to 1). */
    val onZoomChanged: (zoom: Float, panFraction: Float) -> Unit,
)

/** How pages look: dark page mode, search highlights, and the user's highlights and placed signatures by page. */
@Immutable
data class PdfLook(
    val darkPage: Boolean = false,
    val matches: PdfMatches? = null,
    val currentMatch: Int = -1,
    val marks: Map<Int, List<PageMark>> = emptyMap(),
    val signatures: Map<Int, List<PlacedSignature>> = emptyMap(),
    /** Signature boxes are shown as fields to fill only where signatures can be placed. */
    val canSign: Boolean = false,
    /** The Mark up panel's Fill form tool is chosen: fields stand out more. */
    val strongFields: Boolean = false,
)

/**
 * Vertical PDF reading: a `LazyColumn` of pages, each laid out at its real aspect ratio before its
 * bitmap exists (a `surface` placeholder until then), with a "34 / 82" pill while scrolling.
 * Pinch zooms from 1× to 5×; double-tap toggles 1× and 2.5× around the tap; zoomed pages pan sideways.
 *
 * Where the device has Android's newer PDF APIs, a long press selects a word (handles then move either end,
 * and a bar offers Copy, the highlight colours and Note) and screen readers get each page's text. A tap on a
 * link follows it; on a highlight, form field or placed signature it goes to [markup].
 *
 * @param twoPages pages in pairs, the first on its own (see [PdfSpreads]); each row is then one list item.
 * @param chromeVisible whether the top bar is showing; the pill sits under it.
 * @param bottomControls height of the PDF controls, so the last page can scroll clear of them.
 * @param onTap a single tap on a page (shows or hides the top bar and controls).
 * @param onLink a link was tapped.
 * @param onCopy Copy was pressed on a selection.
 * @param markup highlights, notes, form fields and signatures; null where the PDF can't have them.
 * @param placement a signature being placed: taps and long presses wait until it is placed.
 */
@OptIn(FlowPreview::class)
@Composable
fun PdfPages(
    loader: PdfPageLoader,
    pageSizes: List<PageSize>,
    hooks: PdfHooks,
    look: PdfLook,
    twoPages: Boolean,
    chromeVisible: Boolean,
    bottomControls: Dp,
    onTap: () -> Unit,
    onLink: (PdfLinkTarget) -> Unit,
    onCopy: (String) -> Unit,
    markup: PdfMarkupHooks?,
    placement: SignaturePlacementState?,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val currentOnLink by rememberUpdatedState(onLink)
    val currentLook by rememberUpdatedState(look)
    val currentMarkup by rememberUpdatedState(markup)
    val currentPlacement by rememberUpdatedState(placement)
    val selection = remember(loader) { PdfSelectionState(loader) }
    val spots = remember { PdfPageSpots() }
    val gestureArea = remember { CoordinatesRef() }
    val overlay = remember { CoordinatesRef() }
    val withText = rememberAccessibilityOn()
    LaunchedEffect(selection) { selection.run() }
    BackHandler(enabled = selection.selection != null) { selection.clear() }
    val layoutDirection = LocalLayoutDirection.current
    val scope = rememberCoroutineScope()
    val currentOnTap by rememberUpdatedState(onTap)
    val currentHooks by rememberUpdatedState(hooks)
    val pageCount = pageSizes.size
    val spreads = remember(pageCount, twoPages) { PdfSpreads(pageCount, twoPages) }

    val insets = viewerInsets()
    val topInset = insets.only(WindowInsetsSides.Top).asPaddingValues().calculateTopPadding()
    val sides = insets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom).asPaddingValues()
    val startInset = sides.calculateStartPadding(layoutDirection)
    val endInset = sides.calculateEndPadding(layoutDirection)
    // The first page starts below the top bar and the last one ends above the controls; the bars then float
    // over pages as they scroll. In screen pixels, whatever the zoom.
    val topPaddingPx = with(density) { (topInset + CadenDimens.ViewerBarHeight + CadenDimens.PageGap).toPx() }
    val bottomPaddingPx = with(density) { (sides.calculateBottomPadding() + bottomControls + CadenDimens.PageGap).toPx() }

    val zoomState = remember {
        val (zoom, panFraction) = hooks.initialZoom()
        ListZoomState(zoom, panFraction)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .onPlaced { overlay.coordinates = it },
    ) {
        val viewportWidth = constraints.maxWidth
        val viewportHeight = constraints.maxHeight
        SideEffect { zoomState.onViewportWidth(viewportWidth) }
        // Pages fill the width between the insets; at 1× bitmaps render at exactly that many pixels.
        val startInsetPx = with(density) { startInset.roundToPx() }
        val pageWidthPx = viewportWidth - startInsetPx - with(density) { endInset.roundToPx() }
        // In pairs, each page gets half the width, less half the gap between them.
        val gapPx = with(density) { CadenDimens.PageGap.roundToPx() }
        val slotWidthPx = if (spreads.paired) ((pageWidthPx - gapPx) / 2).coerceAtLeast(1) else pageWidthPx
        val slotWidth = with(density) { slotWidthPx.toDp() }
        // Where a page starts across its row (pairs sit side by side; a page on its own is centred).
        val pageLeft: (Int) -> Int = { page ->
            val row = spreads.pages(spreads.spreadOf(page))
            when {
                !spreads.paired -> 0
                row.first == row.last -> (pageWidthPx - slotWidthPx) / 2
                page == row.first -> 0
                else -> slotWidthPx + gapPx
            }
        }
        val rowHeight: (Int) -> Float = { spread -> spreads.pages(spread).maxOf { slotWidthPx / pageSizes[it].aspectRatio } }

        // Not rememberSaveable: a saved pixel offset is wrong once the width changes. The view model
        // keeps the position as page + fraction instead, which fits any width. The viewer survives
        // rotation and window resizes, so the state is rebuilt from that position when the width changes.
        val listState = remember(pageWidthPx, spreads) {
            val position = hooks.readingPosition()
            val spread = spreads.spreadOf(position.page)
            LazyListState(
                firstVisibleItemIndex = spread,
                firstVisibleItemScrollOffset = (position.offsetFraction * rowHeight(spread)).roundToInt(),
            )
        }
        val currentPage by remember(listState, spreads) {
            derivedStateOf {
                val item = listState.centerItemIndex()
                // At the very end a pair counts as its second page, so the last page reads as reached.
                if (!listState.canScrollForward) spreads.pages(item).last else spreads.firstPage(item)
            }
        }

        LaunchedEffect(currentPage) { currentHooks.onPageChanged(currentPage) }

        LaunchedEffect(listState) {
            snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
                .collect { (index, offset) ->
                    val size = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }?.size
                    if (size != null && size > 0) {
                        currentHooks.onPositionChanged(ReadingPosition(spreads.firstPage(index), offset.toFloat() / size))
                    }
                }
        }

        // Pages are rendered again at the new sharpness once zooming has stopped for a moment.
        var renderZoom by remember { mutableFloatStateOf(zoomState.zoom) }
        LaunchedEffect(zoomState) {
            snapshotFlow { zoomState.zoom }.collectLatest { zoom ->
                delay(PdfZoomLevels.SETTLE_MS)
                renderZoom = zoom
            }
        }
        LaunchedEffect(zoomState) {
            snapshotFlow { zoomState.zoom to zoomState.panFraction }
                .drop(1)
                .debounce(PdfZoomLevels.SETTLE_MS)
                .collect { (zoom, pan) -> currentHooks.onZoomChanged(zoom, pan) }
        }
        val renderWidth = (slotWidthPx * renderZoom).roundToInt()

        LaunchedEffect(loader, listState, renderWidth, withText) {
            // A new generation (a form filled in) draws the pages again.
            snapshotFlow { Triple(spreads.pagesIn(listState.visibleItems()), currentPage, loader.generation) }
                .distinctUntilChanged()
                .collectLatest { (visible, center, _) -> loader.renderWindow(visible, center, withText) { renderWidth } }
        }

        // A signature to place starts in the middle of what shows of its page.
        LaunchedEffect(placement) {
            val placing = placement ?: return@LaunchedEffect
            if (placing.bounds != null) return@LaunchedEffect
            val centre = overlay.coordinates?.let {
                spots.visibleCentre(it, placing.page, top = topPaddingPx, bottom = viewportHeight - bottomPaddingPx)
            }
            val size = pageSizes.getOrNull(placing.page) ?: return@LaunchedEffect
            placing.bounds = SignaturePlacementState.startBounds(placing.signature, size, placing.field, centre)
        }

        LaunchedEffect(listState, hooks.jumps) {
            hooks.jumps.collect { jump ->
                // The Copy bar is placed once things stop moving; a jump moves pages without that, so it clears.
                selection.clear()
                when (jump) {
                    is PdfJump.ToPage -> listState.scrollToItem(spreads.spreadOf(jump.page))
                    is PdfJump.ToPlace -> {
                        val page = jump.page.coerceIn(0, pageCount - 1)
                        listState.scrollToItem(spreads.spreadOf(page))
                        val size = pageSizes[page]
                        val y = jump.y
                        if (size.height > 0 && y != null && y > 0f) {
                            // The spot goes just under the top bar, where the page itself would start.
                            listState.scrollBy(y.coerceAtMost(size.height.toFloat()) / size.height * slotWidthPx / size.aspectRatio)
                        }
                    }
                    is PdfJump.ToMatch -> {
                        val page = jump.match.page.coerceIn(0, pageCount - 1)
                        listState.scrollToItem(spreads.spreadOf(page))
                        val box = jump.match.boxes.firstOrNull() ?: return@collect
                        val size = pageSizes[page]
                        if (size.width <= 0 || size.height <= 0) return@collect
                        // Put the match a third of the way down the space under the top bar.
                        val itemHeight = slotWidthPx / size.aspectRatio
                        val zoom = zoomState.zoom
                        val visibleHeight = (viewportHeight - topPaddingPx) / zoom
                        listState.scrollBy(box.top / size.height * itemHeight - visibleHeight / 3f)
                        if (zoom > PdfZoomLevels.MIN) {
                            zoomState.centreOn(startInsetPx + pageLeft(page) + box.centerX() / size.width * slotWidthPx)
                        }
                    }
                }
            }
        }

        // Content padding in the list's own (unzoomed) units, read at layout time so zooming doesn't recompose.
        val contentPadding = remember(zoomState, startInset, endInset, topPaddingPx, bottomPaddingPx) {
            ZoomedPadding(zoomState, density.density, startInset, endInset, topPaddingPx, bottomPaddingPx)
        }
        val panState = rememberScrollableState { delta -> zoomState.panBy(delta) }
        val zoomAround: (Float, Offset) -> Unit = { target, focus ->
            listState.dispatchRawDelta(zoomState.zoomTo(target, focus, topPaddingPx))
        }

        LazyColumn(
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(CadenDimens.PageGap),
            modifier = Modifier
                .fillMaxSize()
                .pinchToZoom(
                    key = listState,
                    panWithOneFinger = { false },
                    onStart = { zoomState.gestureActive = true },
                    onTransform = { centroid, pan, zoom ->
                        zoomAround(zoomState.zoom * zoom, centroid)
                        zoomState.panBy(pan.x)
                        listState.dispatchRawDelta(-pan.y / zoomState.zoom)
                    },
                    onEnd = { zoomState.gestureActive = false },
                )
                .scrollable(panState, Orientation.Horizontal, enabled = zoomState.zoom > PdfZoomLevels.MIN)
                .pointerInput(listState) {
                    detectTapGestures(
                        onTap = { position ->
                            when {
                                selection.selection != null -> selection.clear()
                                // Placing a signature: Place or Cancel finishes first.
                                currentPlacement != null -> Unit
                                else -> scope.tapPage(
                                    loader, spots, gestureArea, position, CadenDimens.LinkTouchSlop.toPx(),
                                    currentLook, currentMarkup, currentOnLink, currentOnTap,
                                )
                            }
                        },
                        onLongPress = { position ->
                            if (currentPlacement == null && selectAt(loader, selection, spots, gestureArea, position)) {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                        },
                        // These gesture modifiers sit outside the zoom layer, so positions are screen pixels.
                        onDoubleTap = { focus ->
                            scope.launch {
                                zoomState.gestureActive = true
                                try {
                                    animate(
                                        initialValue = zoomState.zoom,
                                        targetValue = PdfZoomLevels.doubleTapTarget(zoomState.zoom),
                                        animationSpec = tween(CadenMotion.SLOW_MS, easing = CadenMotion.StandardEasing),
                                    ) { value, _ -> zoomAround(value, focus) }
                                } finally {
                                    zoomState.gestureActive = false
                                }
                            }
                        },
                    )
                }
                // The same layout node as the gestures above, so tap positions can be turned into page points.
                .onPlaced { gestureArea.coordinates = it }
                .zoomedList(zoomState),
        ) {
            if (!spreads.paired) {
                items(count = pageCount, key = { it }, contentType = { "page" }) { index ->
                    PdfPage(
                        loader = loader,
                        index = index,
                        pageCount = pageCount,
                        widthPx = renderWidth,
                        size = pageSizes[index],
                        look = look,
                        modifier = Modifier.fillMaxWidth(),
                        spots = spots,
                        selection = selection,
                        zoom = zoomState.zoom,
                        placement = placement,
                    )
                }
            } else {
                items(count = spreads.count, key = { it }, contentType = { "pair" }) { spread ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(CadenDimens.PageGap, Alignment.CenterHorizontally),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        for (index in spreads.pages(spread)) {
                            PdfPage(
                                loader = loader,
                                index = index,
                                pageCount = pageCount,
                                widthPx = renderWidth,
                                size = pageSizes[index],
                                look = look,
                                modifier = Modifier.width(slotWidth),
                                spots = spots,
                                selection = selection,
                                zoom = zoomState.zoom,
                                placement = placement,
                            )
                        }
                    }
                }
            }
        }

        val selected = selection.selection
        val moving = listState.isScrollInProgress || zoomState.gestureActive || selection.dragging
        val selectedRect = overlay.coordinates?.takeIf { selected != null && !moving && spots.isPlaced(selected.page) }
            ?.let { spots.boxIn(it, selected!!.page, selected.bounds) }
        if (selected != null && selectedRect != null) {
            SelectionToolbar(
                rect = selectedRect,
                topLimit = topPaddingPx,
                onCopy = {
                    onCopy(selected.text)
                    selection.clear()
                },
                onHighlight = markup?.takeIf { it.canMark }?.let { hooks ->
                    { color ->
                        hooks.onHighlight(selected, color)
                        selection.clear()
                    }
                },
                onNote = markup?.takeIf { it.canMark }?.let { hooks ->
                    {
                        hooks.onNote(selected)
                        selection.clear()
                    }
                },
                modifier = Modifier.fillMaxSize(),
                tool = markup?.tool?.invoke(),
                toolColor = markup?.color?.invoke() ?: MarkColor.YELLOW,
            )
        }

        var pillVisible by remember { mutableStateOf(true) }
        LaunchedEffect(listState) {
            snapshotFlow { listState.isScrollInProgress to listState.centerItemIndex() }
                .distinctUntilChanged()
                .collectLatest { (scrolling, _) ->
                    pillVisible = true
                    if (!scrolling) {
                        delay(CadenMotion.PAGE_PILL_HIDE_MS)
                        pillVisible = false
                    }
                }
        }
        PagePill(
            currentPage = currentPage,
            pageCount = pageCount,
            visible = pillVisible,
            top = topInset + if (chromeVisible) CadenDimens.ViewerBarHeight else CadenDimens.PageGap,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = endInset + CadenDimens.PagePillMargin),
        )
    }
}

/**
 * Padding for the zoomed list: the top and bottom stay the same on screen at any zoom (so the first page
 * still starts under the top bar), while the sides scale with the pages.
 */
private class ZoomedPadding(
    private val zoom: ListZoomState,
    private val density: Float,
    private val start: Dp,
    private val end: Dp,
    private val topPx: Float,
    private val bottomPx: Float,
) : PaddingValues {
    override fun calculateTopPadding(): Dp = Dp(topPx / zoom.zoom / density)
    override fun calculateBottomPadding(): Dp = Dp(bottomPx / zoom.zoom / density)
    override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp =
        if (layoutDirection == LayoutDirection.Ltr) start else end
    override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp =
        if (layoutDirection == LayoutDirection.Ltr) end else start
}

/**
 * One page: its bitmap (or a placeholder), dark page mode, form fields that can be filled in, the user's highlights
 * and signatures, search highlights, and selected text with its handles. Screen readers get "Page 3 of 10" and,
 * once read, the page's text. [spots] learns where the page is drawn; [zoom] is how much larger than laid out it is
 * drawn (handles and marks stay the same size on screen). [placement] is a signature being placed, if on this page.
 */
@Composable
internal fun PdfPage(
    loader: PdfPageLoader,
    index: Int,
    pageCount: Int,
    widthPx: Int,
    size: PageSize,
    look: PdfLook,
    modifier: Modifier = Modifier,
    spots: PdfPageSpots? = null,
    selection: PdfSelectionState? = null,
    zoom: Float = 1f,
    placement: SignaturePlacementState? = null,
) {
    val colors = CadenTheme.colors
    val notePainter = painterResource(R.drawable.ic_sticky_note)
    val marks = look.marks[index]
    val signatures = look.signatures[index]
    val fields = loader.fields(index)
    val bitmap = loader.bitmap(index, widthPx)
    val image = remember(bitmap) { bitmap?.asImageBitmap() }
    val filter: ColorFilter? = remember(look.darkPage, colors) {
        // Paper goes to `surface`, a step lighter than the gaps between pages, so page edges stay visible.
        if (look.darkPage) darkPageFilter(paper = colors.darkPage.surface, ink = colors.darkPage.textPrimary) else null
    }
    val highlights = remember(look.matches, look.currentMatch, index) { look.matches.highlightsFor(index, look.currentMatch) }
    val description = stringResource(R.string.viewer_page_description, index + 1, pageCount)
    val pageText = loader.text(index)
    val selected = selection?.selection?.takeIf { it.page == index }
    val placed = remember { CoordinatesRef() }
    DisposableEffect(spots, index) {
        onDispose { spots?.forget(index, placed.coordinates) }
    }
    Box(
        modifier = modifier
            // Handles hang below the text, over the next page: this page is drawn above it while it has them.
            .zIndex(if (selected != null) 1f else 0f)
            .aspectRatio(size.aspectRatio)
            .then(
                if (spots == null) {
                    Modifier
                } else {
                    Modifier.onPlaced {
                        placed.coordinates = it
                        spots.place(index, it, size)
                    }
                },
            )
            .semantics {
                if (pageText.isNullOrBlank()) {
                    contentDescription = description
                } else {
                    text = AnnotatedString("$description\n$pageText")
                }
            }
            .drawBehind {
                if (image == null) {
                    drawRect(colors.surface)
                } else {
                    // An older, smaller bitmap is stretched until the sharp one arrives.
                    drawImage(
                        image = image,
                        dstOffset = IntOffset.Zero,
                        dstSize = IntSize(this.size.width.roundToInt(), this.size.height.roundToInt()),
                        colorFilter = filter,
                    )
                }
                if (fields.isNotEmpty() && !look.darkPage) {
                    val wash = if (look.strongFields) colors.formFieldStrong else colors.formField
                    drawFields(fields, size.width, wash, look.canSign)
                }
                if (marks != null) drawMarks(marks, size.width, colors, notePainter, CadenDimens.NoteBadge.toPx() / zoom)
                if (signatures != null) {
                    drawSignatures(signatures, size.width, if (look.darkPage) colors.darkPage.textPrimary else colors.onPaper)
                }
                if (highlights != null) {
                    drawHighlights(highlights, size.width, hit = colors.searchHit, current = colors.searchHitCurrent)
                }
                if (selected != null) drawSelection(selected, size.width, colors.selection)
            },
    ) {
        if (selected != null && selection != null) {
            SelectionHandles(selected, selection, size.width, zoom, Modifier.matchParentSize())
        }
        if (placement != null && placement.page == index) {
            SignaturePlacementBox(placement, size, zoom, Modifier.matchParentSize())
        }
    }
}

/** Indices of the list items (pages, or pairs of pages) on screen. */
private fun LazyListState.visibleItems(): IntRange {
    val items = layoutInfo.visibleItemsInfo
    return if (items.isEmpty()) IntRange.EMPTY else items.first().index..items.last().index
}

/** The item under the middle of the screen (the first or last one at either end of the list). */
private fun LazyListState.centerItemIndex(): Int {
    val info = layoutInfo
    val items = info.visibleItemsInfo
    if (items.isEmpty()) return firstVisibleItemIndex
    if (!canScrollBackward) return items.first().index
    if (!canScrollForward) return items.last().index
    val center = (info.viewportStartOffset + info.viewportEndOffset) / 2
    return items.minBy { item ->
        when {
            center < item.offset -> item.offset - center
            center > item.offset + item.size -> center - (item.offset + item.size)
            else -> 0
        }
    }.index
}
