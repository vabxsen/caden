package com.vabxsen.caden.viewer.text

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import com.vabxsen.caden.R
import com.vabxsen.caden.ui.components.CadenButton
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenTheme
import com.vabxsen.caden.viewer.ViewerSearch
import com.vabxsen.caden.viewer.viewerInsets

/**
 * "Showing text only" above an old Word file's text, with [onOpenWith] to open it in an app that can show its
 * layout (null when the file can't be handed to another app).
 */
internal class TextOnlyNote(val onOpenWith: (() -> Unit)?)

/**
 * A text file: a lazy list of its lines, selectable, in Inter or (by choice) the system monospace font.
 * Search matches are orange boxes; the current one is stronger and scrolled into view. [textOnly] puts the
 * "Showing text only" note first.
 */
@Composable
internal fun TextViewer(
    document: TextDocument,
    monospace: Boolean,
    search: ViewerSearch,
    modifier: Modifier = Modifier,
    textOnly: TextOnlyNote? = null,
) {
    val colors = CadenTheme.colors
    val layoutDirection = LocalLayoutDirection.current
    val insets = viewerInsets().asPaddingValues()
    val listState = rememberLazyListState()
    val style = if (monospace) CadenTheme.type.documentMono else CadenTheme.type.documentText
    val matches = search.textMatches
    // List items before the first line.
    val header = if (textOnly != null) 1 else 0

    // Bring the current match into view, unless its line is already fully on screen.
    LaunchedEffect(matches, search.current) {
        val match = matches?.matches?.getOrNull(search.current) ?: return@LaunchedEffect
        val info = listState.layoutInfo
        val item = info.visibleItemsInfo.firstOrNull { it.index == match.line + header }
        val onScreen = item != null &&
            item.offset >= info.viewportStartOffset + info.beforeContentPadding &&
            item.offset + item.size <= info.viewportEndOffset - info.afterContentPadding
        if (!onScreen) listState.animateScrollToItem(match.line + header)
    }

    if (document.isEmpty) {
        Text(
            text = stringResource(R.string.text_empty),
            style = CadenTheme.type.body,
            color = colors.textSecondary,
            modifier = modifier
                .fillMaxWidth()
                .padding(
                    start = insets.calculateStartPadding(layoutDirection) + CadenDimens.TextSidePadding,
                    end = insets.calculateEndPadding(layoutDirection) + CadenDimens.TextSidePadding,
                    top = insets.calculateTopPadding() + CadenDimens.ViewerBarHeight + CadenDimens.PageGap,
                ),
        )
        return
    }

    SelectionContainer(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.ime.only(WindowInsetsSides.Bottom)),
    ) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                start = insets.calculateStartPadding(layoutDirection) + CadenDimens.TextSidePadding,
                end = insets.calculateEndPadding(layoutDirection) + CadenDimens.TextSidePadding,
                top = insets.calculateTopPadding() + CadenDimens.ViewerBarHeight + CadenDimens.PageGap,
                bottom = insets.calculateBottomPadding() + CadenDimens.SectionGap,
            ),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (textOnly != null) {
                item(contentType = "note") {
                    Column(
                        modifier = Modifier.padding(bottom = CadenDimens.SectionGap),
                        verticalArrangement = Arrangement.spacedBy(CadenDimens.LabelGap),
                    ) {
                        Text(
                            text = stringResource(R.string.text_only_note),
                            style = CadenTheme.type.metadata,
                            color = colors.textSecondary,
                        )
                        textOnly.onOpenWith?.let { openWith ->
                            CadenButton(
                                text = stringResource(R.string.viewer_open_with),
                                onClick = openWith,
                                icon = R.drawable.ic_open_external,
                            )
                        }
                    }
                }
            }
            items(count = document.lines.size, contentType = { "line" }) { index ->
                val line = document.lines[index]
                val onLine = matches?.byLine?.get(index)
                if (onLine == null) {
                    Text(text = line, style = style, color = colors.textPrimary)
                } else {
                    val highlighted = remember(line, onLine, search.current, matches.queryLength) {
                        highlight(line, onLine, matches, search.current, colors.searchHit, colors.searchHitCurrent)
                    }
                    Text(text = highlighted, style = style, color = colors.textPrimary)
                }
            }
            if (document.truncated) {
                item(contentType = "note") {
                    Text(
                        text = stringResource(R.string.text_truncated),
                        style = CadenTheme.type.metadata,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(top = CadenDimens.SectionGap),
                    )
                }
            }
        }
    }
}

/** [line] with an orange box behind each match on it, stronger behind the current one. */
private fun highlight(
    line: String,
    onLine: List<Int>,
    matches: TextMatches,
    current: Int,
    hit: Color,
    hitCurrent: Color,
): AnnotatedString = buildAnnotatedString {
    var at = 0
    for (index in onLine) {
        val start = matches.matches[index].start
        val end = (start + matches.queryLength).coerceAtMost(line.length)
        append(line, at, start)
        withStyle(SpanStyle(background = if (index == current) hitCurrent else hit)) { append(line, start, end) }
        at = end
    }
    append(line, at, line.length)
}
