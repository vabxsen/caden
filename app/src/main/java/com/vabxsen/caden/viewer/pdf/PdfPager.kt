package com.vabxsen.caden.viewer.pdf

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import com.vabxsen.caden.data.db.MarkColor
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenMotion
import com.vabxsen.caden.viewer.PagePill
import com.vabxsen.caden.viewer.ReadingPosition
import com.vabxsen.caden.viewer.viewerInsets
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Horizontal PDF reading: one page per screen in a `HorizontalPager`, fitted inside the system bars.
 * Pinch and double-tap zoom the page on screen (1× to 5×), and a zoomed page pans with one finger; it goes
 * back to 1× when the page changes. Swiping turns pages only at 1×. Text selection, links and screen reader text
 * work as in [PdfPages].
 *
 * The bars lie over the page, which a tap clears. [coveredTop] and [coveredBottom] are what they cover for longer
 * than that (marking up, placing a signature): the page is then fitted between them, so all of it can be reached.
 */
@Composable
fun PdfPager(
    loader: PdfPageLoader,
    pageSizes: List<PageSize>,
    hooks: PdfHooks,
    look: PdfLook,
    twoPages: Boolean,
    chromeVisible: Boolean,
    coveredTop: Dp,
    coveredBottom: Dp,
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

    val insets = viewerInsets().asPaddingValues()
    val topInset = insets.calculateTopPadding()
    val startInset = insets.calculateStartPadding(layoutDirection)
    val endInset = insets.calculateEndPadding(layoutDirection)
    // Around the room each page is fitted into.
    val pageTop = topInset + coveredTop
    val pageBottom = insets.calculateBottomPadding() + coveredBottom
    // Rebuilt when pages are paired or unpaired, from the saved page.
    val pagerState = key(spreads) {
        rememberPagerState(initialPage = spreads.spreadOf(hooks.readingPosition().page)) { spreads.count }
    }
    val zoom = remember(spreads) { PageZoomState() }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collect { spread ->
            val page = if (spread == spreads.count - 1) spreads.pages(spread).last else spreads.firstPage(spread)
            currentHooks.onPageChanged(page)
            currentHooks.onPositionChanged(ReadingPosition(spreads.firstPage(spread), 0f))
        }
    }
    // A page that leaves the screen goes back to 1×.
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { page -> if (zoom.page != page) zoom.reset(page) }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .onPlaced { overlay.coordinates = it },
    ) {
        val area = with(density) {
            PageZoomState.Size(
                width = constraints.maxWidth - (startInset + endInset).toPx(),
                height = (constraints.maxHeight - (pageTop + pageBottom).toPx()).coerceAtLeast(1f),
            )
        }
        val pageTopPx = with(density) { pageTop.toPx() }
        // Each page (or pair, at one height) as large as fits inside the bars, keeping its shape.
        val gapPx = with(density) { CadenDimens.PageGap.toPx() }
        val fittedIn: (Int, PageZoomState.Size) -> PageZoomState.Size = { spread, room ->
            val pages = spreads.pages(spread)
            val gaps = gapPx * (pages.count() - 1)
            val ratios = pages.sumOf { pageSizes[it].aspectRatio.toDouble() }.toFloat()
            val height = minOf(room.height, (room.width - gaps) / ratios)
            PageZoomState.Size(ratios * height + gaps, height)
        }
        val fitted: (Int) -> PageZoomState.Size = { spread -> fittedIn(spread, area) }
        SideEffect {
            zoom.onRoomChanged(area, middle = pageTopPx + area.height / 2f) { room -> fittedIn(zoom.page, room) }
        }

        var renderZoom by remember { mutableFloatStateOf(PdfZoomLevels.MIN) }
        LaunchedEffect(zoom) {
            snapshotFlow { zoom.zoom }.collectLatest { value ->
                delay(PdfZoomLevels.SETTLE_MS)
                renderZoom = value
            }
        }
        LaunchedEffect(loader, pagerState, renderZoom, area, withText) {
            snapshotFlow {
                val visible = pagerState.layoutInfo.visiblePagesInfo.map { it.index }
                // A new generation (a form filled in) draws the pages again.
                Triple(
                    spreads.pagesIn(if (visible.isEmpty()) IntRange.EMPTY else visible.min()..visible.max()),
                    spreads.firstPage(pagerState.currentPage),
                    loader.generation,
                )
            }
                .distinctUntilChanged()
                .collectLatest { (visible, center, _) ->
                    loader.renderWindow(visible, center, withText) { index ->
                        val spread = spreads.spreadOf(index)
                        val scale = if (spread == zoom.page) renderZoom else PdfZoomLevels.MIN
                        (pageSizes[index].aspectRatio * fitted(spread).height * scale).roundToInt()
                    }
                }
        }

        // A signature to place starts in the middle of what shows of its page.
        LaunchedEffect(placement) {
            val placing = placement ?: return@LaunchedEffect
            if (placing.bounds != null) return@LaunchedEffect
            val centre = overlay.coordinates?.let {
                spots.visibleCentre(it, placing.page, top = pageTopPx, bottom = pageTopPx + area.height)
            }
            val pageSize = pageSizes.getOrNull(placing.page) ?: return@LaunchedEffect
            placing.bounds = SignaturePlacementState.startBounds(placing.signature, pageSize, placing.field, centre)
        }

        LaunchedEffect(pagerState, hooks.jumps) {
            hooks.jumps.collect { jump ->
                selection.clear()
                val page = when (jump) {
                    is PdfJump.ToPage -> jump.page
                    is PdfJump.ToPlace -> jump.page
                    is PdfJump.ToMatch -> jump.match.page
                }
                pagerState.scrollToPage(spreads.spreadOf(page))
            }
        }

        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !zoom.zoomed,
            key = { it },
            modifier = Modifier.fillMaxSize(),
        ) { index ->
            val size = fitted(index)
            val gestureArea = remember { CoordinatesRef() }
            val zoomAround: (Float, Offset) -> Unit = { target, focus ->
                zoom.zoomTo(index, target, focus, size.width, size.height, area)
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = startInset, top = pageTop, end = endInset, bottom = pageBottom)
                    .pinchToZoom(
                        key = index,
                        panWithOneFinger = { zoom.page == index && zoom.zoomed && !selection.dragging },
                        onStart = { zoom.gestureActive = true },
                        onTransform = { centroid, pan, factor ->
                            val focus = centroid - Offset(area.width / 2f, area.height / 2f)
                            val current = if (zoom.page == index) zoom.zoom else PdfZoomLevels.MIN
                            if (factor != 1f) zoomAround(current * factor, focus)
                            if (zoom.page == index) zoom.panBy(pan, size.width, size.height, area)
                        },
                        onEnd = { zoom.gestureActive = false },
                    )
                    .pointerInput(index) {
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
                            onDoubleTap = { tap ->
                                val focus = tap - Offset(area.width / 2f, area.height / 2f)
                                val from = if (zoom.page == index) zoom.zoom else PdfZoomLevels.MIN
                                scope.launch {
                                    zoom.gestureActive = true
                                    try {
                                        animate(
                                            initialValue = from,
                                            targetValue = PdfZoomLevels.doubleTapTarget(from),
                                            animationSpec = tween(CadenMotion.SLOW_MS, easing = CadenMotion.StandardEasing),
                                        ) { value, _ -> zoomAround(value, focus) }
                                    } finally {
                                        zoom.gestureActive = false
                                    }
                                }
                            },
                        )
                    }
                    .onPlaced { gestureArea.coordinates = it },
                contentAlignment = Alignment.Center,
            ) {
                val scale = if (zoom.page == index) renderZoom else PdfZoomLevels.MIN
                // One page, or a pair side by side, zoomed and panned together.
                Row(
                    horizontalArrangement = Arrangement.spacedBy(CadenDimens.PageGap),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .requiredSize(with(density) { size.width.toDp() }, with(density) { size.height.toDp() })
                        .graphicsLayer {
                            if (zoom.page == index) {
                                scaleX = zoom.zoom
                                scaleY = zoom.zoom
                                translationX = zoom.panX
                                translationY = zoom.panY
                            }
                        },
                ) {
                    for (page in spreads.pages(index)) {
                        val pageWidth = pageSizes[page].aspectRatio * size.height
                        PdfPage(
                            loader = loader,
                            index = page,
                            pageCount = pageCount,
                            widthPx = (pageWidth * scale).roundToInt(),
                            size = pageSizes[page],
                            look = look,
                            spots = spots,
                            selection = selection,
                            zoom = if (zoom.page == index) zoom.zoom else PdfZoomLevels.MIN,
                            placement = placement,
                            modifier = Modifier.requiredSize(with(density) { pageWidth.toDp() }, with(density) { size.height.toDp() }),
                        )
                    }
                }
            }
        }

        val selected = selection.selection
        val moving = pagerState.isScrollInProgress || zoom.gestureActive || selection.dragging
        val selectedRect = overlay.coordinates?.takeIf { selected != null && !moving && spots.isPlaced(selected.page) }
            ?.let { spots.boxIn(it, selected!!.page, selected.bounds) }
        if (selected != null && selectedRect != null) {
            SelectionToolbar(
                rect = selectedRect,
                topLimit = with(density) { (topInset + CadenDimens.ViewerBarHeight).toPx() },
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
        LaunchedEffect(pagerState) {
            snapshotFlow { pagerState.isScrollInProgress to pagerState.currentPage }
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
            currentPage = spreads.firstPage(pagerState.currentPage),
            pageCount = pageCount,
            visible = pillVisible,
            top = topInset + if (chromeVisible) CadenDimens.ViewerBarHeight else CadenDimens.PageGap,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = endInset + CadenDimens.PagePillMargin),
        )
    }
}

