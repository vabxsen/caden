package com.vabxsen.caden.viewer.pdf

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.vabxsen.caden.R
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenMotion
import com.vabxsen.caden.ui.theme.CadenShapes
import com.vabxsen.caden.ui.theme.CadenTheme
import com.vabxsen.caden.viewer.ReadingPosition
import com.vabxsen.caden.viewer.viewerInsets
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.roundToInt

/**
 * Vertical PDF reading: a `LazyColumn` of pages, each laid out at its real aspect ratio before its
 * bitmap exists (a `surface` placeholder until then), with a "34 / 82" pill while scrolling.
 *
 * @param initialPosition where to start; read once, when the list is first laid out.
 * @param chromeVisible whether the top bar is showing; the pill sits under it.
 * @param onTap a single tap on a page (shows or hides the top bar).
 * @param onPageChanged the page under the middle of the screen changed.
 * @param onPositionChanged the scroll position changed (to restore it after rotation).
 */
@Composable
fun PdfPages(
    loader: PdfPageLoader,
    pageSizes: List<PageSize>,
    initialPosition: () -> ReadingPosition,
    chromeVisible: Boolean,
    onTap: () -> Unit,
    onPageChanged: (Int) -> Unit,
    onPositionChanged: (ReadingPosition) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnPageChanged by rememberUpdatedState(onPageChanged)
    val currentOnPositionChanged by rememberUpdatedState(onPositionChanged)
    val pageCount = pageSizes.size

    val insets = viewerInsets()
    val topInset = insets.only(WindowInsetsSides.Top).asPaddingValues().calculateTopPadding()
    val sides = insets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom).asPaddingValues()
    val startInset = sides.calculateStartPadding(layoutDirection)
    val endInset = sides.calculateEndPadding(layoutDirection)
    val contentPadding = PaddingValues(
        start = startInset,
        end = endInset,
        // The first page starts below the top bar; the bar then floats over pages as they scroll.
        top = topInset + CadenDimens.ViewerBarHeight + CadenDimens.PageGap,
        bottom = sides.calculateBottomPadding() + CadenDimens.PageGap,
    )

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        // Pages fill the width between the insets; bitmaps render at exactly that many pixels.
        val pageWidthPx = with(density) { constraints.maxWidth - (startInset + endInset).roundToPx() }

        // Not rememberSaveable: a saved pixel offset is wrong once the width changes. The view model
        // keeps the position as page + fraction instead, which fits any width.
        val listState = remember {
            val position = initialPosition()
            val page = position.page.coerceIn(0, pageCount - 1)
            val pageHeightPx = pageWidthPx / pageSizes[page].aspectRatio
            LazyListState(
                firstVisibleItemIndex = page,
                firstVisibleItemScrollOffset = (position.offsetFraction * pageHeightPx).roundToInt(),
            )
        }
        val currentPage by remember(listState) { derivedStateOf { listState.centerItemIndex() } }

        LaunchedEffect(currentPage) { currentOnPageChanged(currentPage) }

        LaunchedEffect(listState) {
            snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
                .collect { (index, offset) ->
                    val size = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }?.size
                    if (size != null && size > 0) {
                        currentOnPositionChanged(ReadingPosition(index, offset.toFloat() / size))
                    }
                }
        }

        LaunchedEffect(loader, listState, pageWidthPx) {
            snapshotFlow { listState.visiblePages() to currentPage }
                .distinctUntilChanged()
                .collectLatest { (visible, center) -> loader.renderWindow(visible, center, pageWidthPx) }
        }

        LazyColumn(
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(CadenDimens.PageGap),
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) { detectTapGestures(onTap = { currentOnTap() }) },
        ) {
            items(count = pageCount, key = { it }, contentType = { "page" }) { index ->
                PdfPage(
                    loader = loader,
                    index = index,
                    pageCount = pageCount,
                    widthPx = pageWidthPx,
                    aspectRatio = pageSizes[index].aspectRatio,
                )
            }
        }

        PagePill(
            listState = listState,
            currentPage = currentPage,
            pageCount = pageCount,
            top = topInset + if (chromeVisible) CadenDimens.ViewerBarHeight else CadenDimens.PageGap,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = endInset + CadenDimens.PagePillMargin),
        )
    }
}

@Composable
private fun PdfPage(
    loader: PdfPageLoader,
    index: Int,
    pageCount: Int,
    widthPx: Int,
    aspectRatio: Float,
) {
    val colors = CadenTheme.colors
    val bitmap = loader.bitmap(index, widthPx)
    val image = remember(bitmap) { bitmap?.asImageBitmap() }
    val description = stringResource(R.string.viewer_page_description, index + 1, pageCount)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio)
            .semantics { contentDescription = description }
            .drawBehind {
                if (image == null) {
                    drawRect(colors.surface)
                } else {
                    // An older, smaller bitmap is stretched until the sharp one arrives.
                    drawImage(
                        image = image,
                        dstOffset = IntOffset.Zero,
                        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                    )
                }
            },
    )
}

/** "34 / 82" at the top right while scrolling; fades out 1.5 s after scrolling stops. */
@Composable
private fun PagePill(
    listState: LazyListState,
    currentPage: Int,
    pageCount: Int,
    top: Dp,
    modifier: Modifier = Modifier,
) {
    val colors = CadenTheme.colors
    var visible by remember { mutableStateOf(true) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress to listState.centerItemIndex() }
            .distinctUntilChanged()
            .collectLatest { (scrolling, _) ->
                visible = true
                if (!scrolling) {
                    delay(CadenMotion.PAGE_PILL_HIDE_MS)
                    visible = false
                }
            }
    }
    val animatedTop by animateDpAsState(
        targetValue = top + CadenDimens.PagePillMargin,
        animationSpec = tween(CadenMotion.STANDARD_MS, easing = CadenMotion.StandardEasing),
        label = "pillTop",
    )
    val label = stringResource(R.string.viewer_page_pill, currentPage + 1, pageCount)
    val description = stringResource(R.string.viewer_page_description, currentPage + 1, pageCount)
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(CadenMotion.FAST_MS, easing = CadenMotion.StandardEasing)),
        exit = fadeOut(tween(CadenMotion.SLOW_MS, easing = CadenMotion.StandardEasing)),
        modifier = modifier.padding(top = animatedTop),
    ) {
        Text(
            text = label,
            style = CadenTheme.type.pageNumber,
            color = colors.textPrimary,
            maxLines = 1,
            modifier = Modifier
                .background(colors.surface, CadenShapes.Pill)
                .padding(
                    horizontal = CadenDimens.PagePillHorizontalPadding,
                    vertical = CadenDimens.PagePillVerticalPadding,
                )
                .clearAndSetSemantics { contentDescription = description },
        )
    }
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
