package com.vabxsen.caden.viewer.pdf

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
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.vabxsen.caden.R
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

/** How pages look: dark page mode and search highlights. */
@Immutable
data class PdfLook(
    val darkPage: Boolean = false,
    val matches: PdfMatches? = null,
    val currentMatch: Int = -1,
)

/**
 * Vertical PDF reading: a `LazyColumn` of pages, each laid out at its real aspect ratio before its
 * bitmap exists (a `surface` placeholder until then), with a "34 / 82" pill while scrolling.
 * Pinch zooms from 1× to 5×; double-tap toggles 1× and 2.5× around the tap; zoomed pages pan sideways.
 *
 * @param chromeVisible whether the top bar is showing; the pill sits under it.
 * @param bottomControls height of the PDF controls, so the last page can scroll clear of them.
 * @param onTap a single tap on a page (shows or hides the top bar and controls).
 */
@OptIn(FlowPreview::class)
@Composable
fun PdfPages(
    loader: PdfPageLoader,
    pageSizes: List<PageSize>,
    hooks: PdfHooks,
    look: PdfLook,
    chromeVisible: Boolean,
    bottomControls: Dp,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val scope = rememberCoroutineScope()
    val currentOnTap by rememberUpdatedState(onTap)
    val currentHooks by rememberUpdatedState(hooks)
    val pageCount = pageSizes.size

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

    BoxWithConstraints(modifier = modifier.fillMaxSize().clipToBounds()) {
        val viewportWidth = constraints.maxWidth
        val viewportHeight = constraints.maxHeight
        SideEffect { zoomState.onViewportWidth(viewportWidth) }
        // Pages fill the width between the insets; at 1× bitmaps render at exactly that many pixels.
        val startInsetPx = with(density) { startInset.roundToPx() }
        val pageWidthPx = viewportWidth - startInsetPx - with(density) { endInset.roundToPx() }

        // Not rememberSaveable: a saved pixel offset is wrong once the width changes. The view model
        // keeps the position as page + fraction instead, which fits any width. The viewer survives
        // rotation and window resizes, so the state is rebuilt from that position when the width changes.
        val listState = remember(pageWidthPx) {
            val position = hooks.readingPosition()
            val page = position.page.coerceIn(0, pageCount - 1)
            val pageHeightPx = pageWidthPx / pageSizes[page].aspectRatio
            LazyListState(
                firstVisibleItemIndex = page,
                firstVisibleItemScrollOffset = (position.offsetFraction * pageHeightPx).roundToInt(),
            )
        }
        val currentPage by remember(listState) { derivedStateOf { listState.centerItemIndex() } }

        LaunchedEffect(currentPage) { currentHooks.onPageChanged(currentPage) }

        LaunchedEffect(listState) {
            snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
                .collect { (index, offset) ->
                    val size = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }?.size
                    if (size != null && size > 0) {
                        currentHooks.onPositionChanged(ReadingPosition(index, offset.toFloat() / size))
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
        val renderWidth = (pageWidthPx * renderZoom).roundToInt()

        LaunchedEffect(loader, listState, renderWidth) {
            snapshotFlow { listState.visiblePages() to currentPage }
                .distinctUntilChanged()
                .collectLatest { (visible, center) -> loader.renderWindow(visible, center) { renderWidth } }
        }

        LaunchedEffect(listState, hooks.jumps) {
            hooks.jumps.collect { jump ->
                when (jump) {
                    is PdfJump.ToPage -> listState.scrollToItem(jump.page.coerceIn(0, pageCount - 1))
                    is PdfJump.ToMatch -> {
                        val page = jump.match.page.coerceIn(0, pageCount - 1)
                        listState.scrollToItem(page)
                        val box = jump.match.boxes.firstOrNull() ?: return@collect
                        val size = pageSizes[page]
                        if (size.width <= 0 || size.height <= 0) return@collect
                        // Put the match a third of the way down the space under the top bar.
                        val itemHeight = pageWidthPx / size.aspectRatio
                        val zoom = zoomState.zoom
                        val visibleHeight = (viewportHeight - topPaddingPx) / zoom
                        listState.scrollBy(box.top / size.height * itemHeight - visibleHeight / 3f)
                        if (zoom > PdfZoomLevels.MIN) {
                            zoomState.centreOn(startInsetPx + box.centerX() / size.width * pageWidthPx)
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
                        onTap = { currentOnTap() },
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
                .zoomedList(zoomState),
        ) {
            items(count = pageCount, key = { it }, contentType = { "page" }) { index ->
                PdfPage(
                    loader = loader,
                    index = index,
                    pageCount = pageCount,
                    widthPx = renderWidth,
                    size = pageSizes[index],
                    look = look,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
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

/** One page: its bitmap (or a placeholder), dark page mode and search highlights. */
@Composable
internal fun PdfPage(
    loader: PdfPageLoader,
    index: Int,
    pageCount: Int,
    widthPx: Int,
    size: PageSize,
    look: PdfLook,
    modifier: Modifier = Modifier,
) {
    val colors = CadenTheme.colors
    val bitmap = loader.bitmap(index, widthPx)
    val image = remember(bitmap) { bitmap?.asImageBitmap() }
    val filter: ColorFilter? = remember(look.darkPage, colors) {
        // Paper goes to `surface`, a step lighter than the gaps between pages, so page edges stay visible.
        if (look.darkPage) darkPageFilter(paper = colors.surface, ink = colors.textPrimary) else null
    }
    val highlights = remember(look.matches, look.currentMatch, index) { look.matches.highlightsFor(index, look.currentMatch) }
    val description = stringResource(R.string.viewer_page_description, index + 1, pageCount)
    Box(
        modifier = modifier
            .aspectRatio(size.aspectRatio)
            .semantics { contentDescription = description }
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
                if (highlights != null) {
                    drawHighlights(highlights, size.width, hit = colors.searchHit, current = colors.searchHitCurrent)
                }
            },
    )
}

/** Indices of the pages on screen. */
private fun LazyListState.visiblePages(): IntRange {
    val items = layoutInfo.visibleItemsInfo
    return if (items.isEmpty()) IntRange.EMPTY else items.first().index..items.last().index
}

/** The page under the middle of the screen (the first or last page at either end of the list). */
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
