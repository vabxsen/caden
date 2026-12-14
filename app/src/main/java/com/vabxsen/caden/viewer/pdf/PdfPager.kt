package com.vabxsen.caden.viewer.pdf

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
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
 * back to 1× when the page changes. Swiping turns pages only at 1×.
 */
@Composable
fun PdfPager(
    loader: PdfPageLoader,
    pageSizes: List<PageSize>,
    hooks: PdfHooks,
    look: PdfLook,
    chromeVisible: Boolean,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val scope = rememberCoroutineScope()
    val currentOnTap by rememberUpdatedState(onTap)
    val currentHooks by rememberUpdatedState(hooks)
    val pageCount = pageSizes.size

    val insets = viewerInsets().asPaddingValues()
    val topInset = insets.calculateTopPadding()
    val endInset = insets.calculateEndPadding(layoutDirection)
    val pagerState = rememberPagerState(initialPage = hooks.readingPosition().page.coerceIn(0, pageCount - 1)) { pageCount }
    val zoom = remember { PageZoomState() }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collect { page ->
            currentHooks.onPageChanged(page)
            currentHooks.onPositionChanged(ReadingPosition(page, 0f))
        }
    }
    // A page that leaves the screen goes back to 1×.
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { page -> if (zoom.page != page) zoom.reset(page) }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize().clipToBounds()) {
        val area = with(density) {
            PageZoomState.Size(
                width = constraints.maxWidth - (insets.calculateStartPadding(layoutDirection) + endInset).toPx(),
                height = constraints.maxHeight - (topInset + insets.calculateBottomPadding()).toPx(),
            )
        }
        // Each page as large as fits inside the bars, keeping its shape.
        val fitted: (Int) -> PageZoomState.Size = { index ->
            val ratio = pageSizes[index].aspectRatio
            if (area.width / ratio <= area.height) {
                PageZoomState.Size(area.width, area.width / ratio)
            } else {
                PageZoomState.Size(area.height * ratio, area.height)
            }
        }

        var renderZoom by remember { mutableFloatStateOf(PdfZoomLevels.MIN) }
        LaunchedEffect(zoom) {
            snapshotFlow { zoom.zoom }.collectLatest { value ->
                delay(PdfZoomLevels.SETTLE_MS)
                renderZoom = value
            }
        }
        LaunchedEffect(loader, pagerState, renderZoom, area) {
            snapshotFlow {
                val visible = pagerState.layoutInfo.visiblePagesInfo.map { it.index }
                (if (visible.isEmpty()) IntRange.EMPTY else visible.min()..visible.max()) to pagerState.currentPage
            }
                .distinctUntilChanged()
                .collectLatest { (visible, center) ->
                    loader.renderWindow(visible, center) { index ->
                        val scale = if (index == zoom.page) renderZoom else PdfZoomLevels.MIN
                        (fitted(index).width * scale).roundToInt()
                    }
                }
        }

        LaunchedEffect(pagerState, hooks.jumps) {
            hooks.jumps.collect { jump ->
                val page = when (jump) {
                    is PdfJump.ToPage -> jump.page
                    is PdfJump.ToMatch -> jump.match.page
                }
                pagerState.scrollToPage(page.coerceIn(0, pageCount - 1))
            }
        }

        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !zoom.zoomed,
            key = { it },
            modifier = Modifier.fillMaxSize(),
        ) { index ->
            val size = fitted(index)
            val zoomAround: (Float, Offset) -> Unit = { target, focus ->
                zoom.zoomTo(index, target, focus, size.width, size.height, area)
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(insets)
                    .pinchToZoom(
                        key = index,
                        panWithOneFinger = { zoom.page == index && zoom.zoomed },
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
                            onTap = { currentOnTap() },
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
                    },
                contentAlignment = Alignment.Center,
            ) {
                val scale = if (zoom.page == index) renderZoom else PdfZoomLevels.MIN
                PdfPage(
                    loader = loader,
                    index = index,
                    pageCount = pageCount,
                    widthPx = (size.width * scale).roundToInt(),
                    size = pageSizes[index],
                    look = look,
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
                )
            }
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
            currentPage = pagerState.currentPage,
            pageCount = pageCount,
            visible = pillVisible,
            top = topInset + if (chromeVisible) CadenDimens.ViewerBarHeight else CadenDimens.PageGap,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = endInset + CadenDimens.PagePillMargin),
        )
    }
}

