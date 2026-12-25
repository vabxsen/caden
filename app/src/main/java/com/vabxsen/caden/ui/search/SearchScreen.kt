package com.vabxsen.caden.ui.search

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vabxsen.caden.R
import com.vabxsen.caden.data.files.FileKind
import com.vabxsen.caden.ui.components.CadenIconButton
import com.vabxsen.caden.ui.components.CadenListScreen
import com.vabxsen.caden.ui.components.EmptyLine
import com.vabxsen.caden.ui.components.SectionLabel
import com.vabxsen.caden.ui.library.FileActionsSheet
import com.vabxsen.caden.ui.library.LibraryFileRow
import com.vabxsen.caden.ui.library.LibraryFileUi
import com.vabxsen.caden.ui.library.PhoneAccessPrompt
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenShapes
import com.vabxsen.caden.ui.theme.CadenTheme

/**
 * Search: the field is focused on open. File names in Recents, Starred, granted folders and (once allowed) the whole
 * phone are searched as you type, and results are grouped by type. Tap opens; long-press offers Star, Share and so on.
 */
@Composable
fun SearchScreen(
    onBack: () -> Unit,
    onOpen: (LibraryFileUi) -> Unit,
    onMessage: (String) -> Unit,
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // Kept in the view model too (saved state), so rotation and process death keep the query.
    val query = rememberTextFieldState(viewModel.initialQuery)
    LaunchedEffect(query) { snapshotFlow { query.text.toString() }.collect(viewModel::onQueryChanged) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    var selected by remember { mutableStateOf<LibraryFileUi?>(null) }
    // Back from the system settings, or from an app that added or deleted files.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }

    CadenListScreen(modifier = Modifier.imePadding()) {
        item(key = "field", contentType = "field") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CadenIconButton(
                    icon = R.drawable.ic_arrow_left,
                    contentDescription = stringResource(R.string.action_back),
                    onClick = onBack,
                )
                Spacer(Modifier.width(CadenDimens.SearchBackGap))
                SearchField(
                    state = query,
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focusRequester),
                )
            }
        }
        if (state.searched.isNotEmpty() && state.empty) {
            item(key = "none", contentType = "empty") {
                Spacer(Modifier.height(CadenDimens.SectionGap))
                EmptyLine(stringResource(if (state.indexing) R.string.search_looking else R.string.search_no_results))
            }
        }
        state.groups.forEach { group ->
            item(key = "label:" + group.kind.name, contentType = "label") {
                Spacer(Modifier.height(CadenDimens.SectionGap))
                SectionLabel(stringResource(group.kind.searchGroupRes))
                Spacer(Modifier.height(CadenDimens.LabelGap))
            }
            items(group.files, key = { group.kind.name + ":" + it.uri }, contentType = { "file" }) { file ->
                LibraryFileRow(
                    file = file,
                    onOpen = onOpen,
                    onLongPress = { selected = it },
                    modifier = Modifier.padding(bottom = CadenDimens.RowGap),
                )
            }
        }
        if (!state.phoneAccess) {
            item(key = "phone-access", contentType = "prompt") {
                Spacer(Modifier.height(CadenDimens.SectionGap))
                PhoneAccessPrompt(onAnswered = viewModel::refresh, onMessage = onMessage)
            }
        }
    }

    selected?.let { file ->
        FileActionsSheet(
            file = file,
            onDismiss = { selected = null },
            onToggleStar = { viewModel.toggleStar(file) },
            onRemoveFromRecents = { viewModel.removeFromRecents(file) },
            onMessage = onMessage,
        )
    }
}

/** The heading over one type's results. */
@get:StringRes
private val FileKind.searchGroupRes: Int
    get() = when (this) {
        FileKind.PDF -> R.string.search_group_pdf
        FileKind.DOCX, FileKind.DOC -> R.string.search_group_word
        FileKind.XLSX, FileKind.XLS -> R.string.search_group_excel
        FileKind.CSV -> R.string.search_group_csv
        FileKind.TXT -> R.string.search_group_text
        FileKind.PPTX -> R.string.search_group_powerpoint
        FileKind.EPUB -> R.string.search_group_epub
    }

@Composable
private fun SearchField(
    state: TextFieldState,
    modifier: Modifier = Modifier,
) {
    val colors = CadenTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val hint = stringResource(R.string.search_hint)
    BasicTextField(
        state = state,
        modifier = modifier,
        lineLimits = TextFieldLineLimits.SingleLine,
        textStyle = CadenTheme.type.body.copy(color = colors.textPrimary),
        cursorBrush = SolidColor(colors.accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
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
                Icon(
                    painter = painterResource(R.drawable.ic_search),
                    contentDescription = null,
                    modifier = Modifier.size(CadenDimens.SearchFieldIcon),
                    tint = colors.textSecondary,
                )
                Spacer(Modifier.width(CadenDimens.SearchFieldIconGap))
                Box(Modifier.weight(1f)) {
                    if (state.text.isEmpty()) {
                        Text(
                            text = hint,
                            style = CadenTheme.type.body,
                            color = colors.textSecondary,
                            maxLines = 1,
                        )
                    }
                    innerTextField()
                }
            }
        },
    )
}
