package com.vabxsen.caden.viewer.office

import android.view.View
import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.vabxsen.caden.R
import com.vabxsen.caden.data.files.FileResult
import com.vabxsen.caden.ui.theme.CadenColors
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenMotion
import com.vabxsen.caden.ui.theme.CadenShapes
import com.vabxsen.caden.ui.theme.CadenTheme
import com.vabxsen.caden.viewer.DelayedSpinner
import com.vabxsen.caden.viewer.PagePill
import com.vabxsen.caden.viewer.ReadingPosition
import com.vabxsen.caden.viewer.ViewerContent
import com.vabxsen.caden.viewer.viewerInsets
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.InputStream
import kotlin.math.roundToInt

/** What the office viewers need from the view model. */
internal class OfficeHooks(
    val openDocument: () -> FileResult<InputStream>,
    val readingPosition: () -> ReadingPosition,
    /** EPUB: where to open the book (an EPUB CFI), or null for the start. */
    val bookPosition: () -> String?,
    val activeSheet: () -> Int,
    val commands: Flow<OfficeCommand>,
    val onEvent: (OfficeEvent) -> Unit,
    val onSelectSheet: (Int) -> Unit,
)

/**
 * A Word document or a PowerPoint deck: white pages (slides) on the dark background, scaled to the screen
 * width, with the page pill. Like the PDF viewer it runs under the top bar, so hiding the bar (a tap) doesn't
 * move the pages.
 */
@Composable
internal fun WordDocument(
    content: ViewerContent.Office,
    hooks: OfficeHooks,
    chromeVisible: Boolean,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val layoutDirection = LocalLayoutDirection.current
    val insets = viewerInsets().asPaddingValues()
    val top = insets.calculateTopPadding()
    val pageInsets = PageInsets(
        top = top + CadenDimens.ViewerBarHeight,
        end = insets.calculateEndPadding(layoutDirection),
        bottom = insets.calculateBottomPadding(),
        start = insets.calculateStartPadding(layoutDirection),
    )
    var page by remember { mutableIntStateOf(0) }
    var scrollTick by remember { mutableIntStateOf(0) }
    var pillVisible by remember { mutableStateOf(false) }
    LaunchedEffect(scrollTick) {
        if (scrollTick == 0) return@LaunchedEffect
        pillVisible = true
        delay(CadenMotion.PAGE_PILL_HIDE_MS)
        pillVisible = false
    }
    val currentOnTap by rememberUpdatedState(onTap)
    val onEvent: (OfficeEvent) -> Unit = remember(hooks) {
        { event ->
            when (event) {
                is OfficeEvent.Scrolled -> {
                    page = event.page
                    scrollTick++
                }
                OfficeEvent.Tapped -> currentOnTap()
                else -> Unit
            }
            hooks.onEvent(event)
        }
    }

    Box(modifier.fillMaxSize()) {
        OfficeWebViewHost(
            format = content.format,
            mimeType = content.mimeType,
            ready = content.ready,
            hooks = hooks,
            onEvent = onEvent,
            pageInsets = pageInsets,
            dark = false,
            // While searching, the keyboard takes the bottom of the screen; matches scroll into the rest.
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.ime.only(WindowInsetsSides.Bottom)),
        )
        val pageCount = content.pageCount
        if (content.ready && pageCount != null) {
            PagePill(
                currentPage = page.coerceIn(0, pageCount - 1),
                pageCount = pageCount,
                visible = pillVisible,
                top = top + if (chromeVisible) CadenDimens.ViewerBarHeight else CadenDimens.PageGap,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = pageInsets.end + CadenDimens.PagePillMargin),
            )
        }
        if (!content.ready) DelayedSpinner(Modifier.align(Alignment.Center))
    }
}

/**
 * A spreadsheet or CSV file: the sheet between the top bar and the sheet tabs (native chips, shown when
 * there are two or more sheets). The sheet stays clear of the system bars and the keyboard.
 */
@Composable
internal fun Spreadsheet(
    content: ViewerContent.Office,
    hooks: OfficeHooks,
    modifier: Modifier = Modifier,
) {
    val insets = viewerInsets()
    Column(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(insets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(top = CadenDimens.ViewerBarHeight)
            .windowInsetsPadding(insets.union(WindowInsets.ime).only(WindowInsetsSides.Bottom)),
    ) {
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            OfficeWebViewHost(
                format = content.format,
                mimeType = content.mimeType,
                ready = content.ready,
                hooks = hooks,
                onEvent = hooks.onEvent,
                pageInsets = null,
                dark = false,
                modifier = Modifier.fillMaxSize(),
            )
            if (!content.ready) DelayedSpinner(Modifier.align(Alignment.Center))
        }
        if (content.ready && content.sheets.size > 1) {
            SheetTabs(
                sheets = content.sheets,
                active = content.activeSheet,
                onSelect = hooks.onSelectSheet,
            )
        }
    }
}

/**
 * An EPUB: pages that turn sideways, filling the screen inside the system bars. Caden's bars lie over the page
 * while shown (a tap in the middle shows or hides them), so the text never moves. [dark] is the page mode
 * (light text on Caden's background).
 */
@Composable
internal fun EpubBook(
    content: ViewerContent.Office,
    hooks: OfficeHooks,
    dark: Boolean,
    onTap: () -> Unit,
    onPageTurn: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val layoutDirection = LocalLayoutDirection.current
    val insets = viewerInsets().asPaddingValues()
    val pageInsets = PageInsets(
        top = insets.calculateTopPadding() + CadenDimens.SectionGap,
        end = insets.calculateEndPadding(layoutDirection),
        bottom = insets.calculateBottomPadding() + CadenDimens.SectionGap,
        start = insets.calculateStartPadding(layoutDirection),
    )
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnPageTurn by rememberUpdatedState(onPageTurn)
    val onEvent: (OfficeEvent) -> Unit = remember(hooks) {
        { event ->
            when {
                event == OfficeEvent.Tapped -> currentOnTap()
                event is OfficeEvent.Located && event.turned -> currentOnPageTurn()
            }
            hooks.onEvent(event)
        }
    }
    val colors = CadenTheme.colors
    Box(
        modifier
            .fillMaxSize()
            .background(if (dark) colors.darkPage.background else colors.paper),
    ) {
        OfficeWebViewHost(
            format = content.format,
            mimeType = content.mimeType,
            ready = content.ready,
            hooks = hooks,
            onEvent = onEvent,
            pageInsets = pageInsets,
            dark = dark,
            modifier = Modifier.fillMaxSize(),
        )
        if (!content.ready) DelayedSpinner(Modifier.align(Alignment.Center))
    }
}

/** The page's own padding, in dp (the page's CSS pixels): clear of the bars, the cutout and the top bar. */
internal data class PageInsets(val top: Dp, val end: Dp, val bottom: Dp, val start: Dp)

/**
 * Hosts the locked-down WebView. It lives as long as this composable (the viewer survives rotation, so
 * the document isn't reloaded); it is paused with the screen and destroyed when the viewer closes.
 */
@Composable
private fun OfficeWebViewHost(
    format: OfficeFormat,
    mimeType: String,
    ready: Boolean,
    hooks: OfficeHooks,
    onEvent: (OfficeEvent) -> Unit,
    pageInsets: PageInsets?,
    dark: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = CadenTheme.colors
    val strings = OfficeStrings(
        emptySheet = stringResource(R.string.sheet_empty),
    )
    val currentOnEvent by rememberUpdatedState(onEvent)
    val currentColors by rememberUpdatedState(colors)
    var webView by remember { mutableStateOf<WebView?>(null) }

    AndroidView(
        factory = { context ->
            val created = createOfficeWebView(
                context = context,
                backgroundColor = colors.background.toArgb(),
                mimeType = mimeType,
                openDocument = hooks.openDocument,
                onEvent = { currentOnEvent(it) },
            )
            if (created == null) {
                // Reported after this frame, not while the view is being built.
                View(context).also { it.post { currentOnEvent(OfficeEvent.WebViewUnavailable) } }
            } else {
                val config = pageConfig(
                    format = format,
                    colors = colors,
                    strings = strings,
                    insets = pageInsets,
                    position = hooks.readingPosition(),
                    bookPosition = hooks.bookPosition(),
                    sheet = hooks.activeSheet(),
                    dark = dark,
                )
                created.loadUrl(officePageUrl(format, config.toString()))
                webView = created
                created
            }
        },
        onRelease = { view -> (view as? WebView)?.destroy() },
        // Hidden until the page has laid out the file and restored the reading position: no flash.
        modifier = modifier.alpha(if (ready) 1f else 0f),
    )

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, webView) {
        val view = webView
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> view?.onPause()
                Lifecycle.Event.ON_RESUME -> view?.onResume()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Search and tab commands only make sense once the page is ready.
    LaunchedEffect(webView, ready) {
        val view = webView ?: return@LaunchedEffect
        if (!ready) return@LaunchedEffect
        hooks.commands.collect { command -> view.run(command, format, { currentColors }) { currentOnEvent(it) } }
    }

    // EPUB: the moon button switches the page mode without reloading (the start-up value is in the config).
    LaunchedEffect(webView, ready, dark) {
        val view = webView ?: return@LaunchedEffect
        if (ready && format == OfficeFormat.EPUB) view.evaluateJavascript("Caden.setDark($dark)", null)
    }

    // A theme change while the document is open: new colours without reloading.
    LaunchedEffect(webView, colors) {
        val view = webView ?: return@LaunchedEffect
        view.setBackgroundColor(colors.background.toArgb())
        view.evaluateJavascript("window.Caden && Caden.setColors(${colors.toJson()})", null)
    }

    // Rotation or a cutout change moves the bars; the page adjusts its padding without reloading.
    LaunchedEffect(webView, pageInsets) {
        val view = webView ?: return@LaunchedEffect
        if (pageInsets != null) view.evaluateJavascript("window.Caden && Caden.setInsets(${pageInsets.toJson()})", null)
    }
}

/** Text the pages show themselves (they have no access to Android resources). */
private class OfficeStrings(val emptySheet: String)

/** The page's start-up settings: format, colours from the theme, insets and where to start reading. */
private fun pageConfig(
    format: OfficeFormat,
    colors: CadenColors,
    strings: OfficeStrings,
    insets: PageInsets?,
    position: ReadingPosition,
    bookPosition: String?,
    sheet: Int,
    dark: Boolean,
): JsonObject = buildJsonObject {
    put("format", format.configName)
    put("colors", colors.toJson())
    put("pageGap", CadenDimens.PageGap.value)
    if (insets != null) put("insets", insets.toJson())
    putJsonObject("restore") {
        put("page", position.page)
        put("fraction", position.offsetFraction)
        if (bookPosition != null) put("cfi", bookPosition)
    }
    put("dark", dark)
    put("sheet", sheet)
    putJsonObject("strings") {
        put("emptySheet", strings.emptySheet)
    }
}

/** The theme's colours for the page (they become CSS variables there). */
private fun CadenColors.toJson(): JsonObject = buildJsonObject {
    val colors = this@toJson
    put("background", colors.background.cssHex())
    put("textSecondary", colors.textSecondary.cssHex())
    put("accent", colors.accent.cssHex())
    put("paper", colors.paper.cssHex())
    put("paperHeader", colors.paperHeader.cssHex())
    put("paperGrid", colors.paperGrid.cssHex())
    put("onPaper", colors.onPaper.cssHex())
    put("textPrimary", colors.textPrimary.cssHex())
    put("searchHit", colors.searchHit.cssRgba())
    put("searchHitCurrent", colors.searchHitCurrent.cssRgba())
    // EPUB's dark page keeps the dark set's colours in either theme.
    put("darkBackground", colors.darkPage.background.cssHex())
    put("darkText", colors.darkPage.textPrimary.cssHex())
    put("darkTextSecondary", colors.darkPage.textSecondary.cssHex())
    put("darkAccent", colors.darkPage.accent.cssHex())
}

private fun PageInsets.toJson(): JsonObject = buildJsonObject {
    put("top", top.value)
    put("right", end.value)
    put("bottom", bottom.value)
    put("left", start.value)
}

private fun Color.cssHex(): String = "#%06X".format(toArgb() and 0xFFFFFF)

private fun Color.cssRgba(): String {
    val argb = toArgb()
    return "rgba(${argb shr 16 and 0xFF}, ${argb shr 8 and 0xFF}, ${argb and 0xFF}, ${(alpha * 100).roundToInt() / 100.0})"
}

/** The sheet tabs: a scrollable row of chips under the sheet. The selected tab is a light chip. */
@Composable
private fun SheetTabs(
    sheets: List<String>,
    active: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CadenTheme.colors
    val listState = rememberLazyListState()
    // Keep the selected tab in view, including when a search match switches tabs.
    LaunchedEffect(active) {
        val visible = listState.layoutInfo.visibleItemsInfo
        val fullyVisible = visible.any {
            it.index == active && it.offset >= 0 && it.offset + it.size <= listState.layoutInfo.viewportEndOffset
        }
        if (!fullyVisible) listState.animateScrollToItem(active)
    }
    val description = stringResource(R.string.sheet_tabs)
    LazyRow(
        state = listState,
        contentPadding = PaddingValues(
            horizontal = CadenDimens.ScreenHorizontal,
            vertical = CadenDimens.SheetTabsVerticalPadding,
        ),
        horizontalArrangement = Arrangement.spacedBy(CadenDimens.ChipGap),
        modifier = modifier
            .fillMaxWidth()
            .background(colors.background)
            .selectableGroup()
            .semantics { contentDescription = description },
    ) {
        itemsIndexed(sheets) { index, name ->
            SheetTab(name = name, selected = index == active, onClick = { onSelect(index) })
        }
    }
}

/** Drawn like a source chip (40 dp) inside a 44 dp touch target. */
@Composable
private fun SheetTab(name: String, selected: Boolean, onClick: () -> Unit) {
    val colors = CadenTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val touchPadding = (CadenDimens.MinTouchTarget - CadenDimens.ChipHeight) / 2
    Box(
        modifier = Modifier
            .selectable(
                selected = selected,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            )
            .padding(vertical = touchPadding),
    ) {
        Box(
            modifier = Modifier
                .heightIn(min = CadenDimens.ChipHeight)
                .widthIn(max = CadenDimens.SheetTabMaxWidth)
                .clip(CadenShapes.Chip)
                .background(if (selected) colors.textPrimary else colors.surface)
                .indication(interactionSource, ripple())
                .padding(horizontal = CadenDimens.ChipHorizontalPadding, vertical = CadenDimens.ChipVerticalPadding),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = name,
                style = CadenTheme.type.chipLabel,
                color = if (selected) colors.background else colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
