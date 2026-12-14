package com.vabxsen.caden.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import com.vabxsen.caden.R
import com.vabxsen.caden.ui.components.CadenIconButton
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenShapes
import com.vabxsen.caden.ui.theme.CadenTheme
import kotlinx.coroutines.flow.drop

/**
 * Search inside the open file, in place of the top bar: close, the query, "3 of 12", and up/down to step
 * through matches. Shared by the Word, Excel, CSV and text viewers (and PDF search in Phase 5).
 */
@Composable
internal fun ViewerSearchBar(
    search: ViewerSearch,
    onQueryChange: (String) -> Unit,
    onStep: (forward: Boolean) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CadenTheme.colors
    val query = rememberTextFieldState(search.query)
    val focusRequester = remember { FocusRequester() }
    val currentOnQueryChange by rememberUpdatedState(onQueryChange)
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    LaunchedEffect(query) {
        snapshotFlow { query.text.toString() }.drop(1).collect { currentOnQueryChange(it) }
    }
    val hasMatches = search.total > 0

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.background)
            .windowInsetsPadding(viewerInsets().only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .height(CadenDimens.ViewerBarHeight)
            .padding(horizontal = CadenDimens.ScreenHorizontal),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CadenIconButton(
            icon = R.drawable.ic_arrow_left,
            contentDescription = stringResource(R.string.search_close),
            onClick = onClose,
        )
        Spacer(Modifier.width(CadenDimens.SearchBarGap))
        SearchInFileField(
            state = query,
            count = countLabel(search),
            onSearch = { if (hasMatches) onStep(true) },
            modifier = Modifier
                .weight(1f)
                .focusRequester(focusRequester),
        )
        Spacer(Modifier.width(CadenDimens.SearchBarGap))
        CadenIconButton(
            icon = R.drawable.ic_chevron_up,
            contentDescription = stringResource(R.string.search_previous),
            onClick = { if (hasMatches) onStep(false) },
            tint = if (hasMatches) colors.textPrimary else colors.textSecondary,
        )
        Spacer(Modifier.width(CadenDimens.SearchBarGap))
        CadenIconButton(
            icon = R.drawable.ic_chevron_down,
            contentDescription = stringResource(R.string.search_next),
            onClick = { if (hasMatches) onStep(true) },
            tint = if (hasMatches) colors.textPrimary else colors.textSecondary,
        )
    }
}

/** "3 of 12", "10000+" when the search stopped early, "No matches", or nothing before typing. */
@Composable
private fun countLabel(search: ViewerSearch): String? = when {
    search.query.isEmpty() -> null
    // A PDF is searched page by page; the count shows once there is a current match.
    search.searching && search.current < 0 -> stringResource(R.string.search_searching)
    search.total == 0 -> stringResource(R.string.search_none)
    search.capped -> stringResource(R.string.search_count_capped, search.current + 1, search.total)
    else -> stringResource(R.string.search_count, search.current + 1, search.total)
}

@Composable
private fun SearchInFileField(
    state: TextFieldState,
    count: String?,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CadenTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val hint = stringResource(R.string.search_in_file_hint)
    BasicTextField(
        state = state,
        modifier = modifier,
        lineLimits = TextFieldLineLimits.SingleLine,
        textStyle = CadenTheme.type.body.copy(color = colors.textPrimary),
        cursorBrush = SolidColor(colors.accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        onKeyboardAction = { onSearch() },
        interactionSource = interactionSource,
        decorator = TextFieldDecorator { innerTextField ->
            Row(
                modifier = Modifier
                    .heightIn(min = CadenDimens.SearchFieldHeight)
                    .clip(CadenShapes.Field)
                    .background(colors.surface)
                    .border(
                        width = CadenDimens.FieldBorderWidth,
                        color = if (focused) colors.accent else colors.surface,
                        shape = CadenShapes.Field,
                    )
                    .padding(horizontal = CadenDimens.FieldHorizontalPadding),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    if (state.text.isEmpty()) {
                        Text(text = hint, style = CadenTheme.type.body, color = colors.textSecondary, maxLines = 1)
                    }
                    innerTextField()
                }
                if (count != null) {
                    Spacer(Modifier.width(CadenDimens.SearchBarGap))
                    Text(
                        text = count,
                        style = CadenTheme.type.pageNumber,
                        color = colors.textSecondary,
                        maxLines = 1,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
        },
    )
}
