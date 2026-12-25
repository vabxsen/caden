package com.vabxsen.caden.ui.browse

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vabxsen.caden.R
import com.vabxsen.caden.data.files.FileKind
import com.vabxsen.caden.ui.components.CadenButton
import com.vabxsen.caden.ui.components.CadenIconButton
import com.vabxsen.caden.ui.components.CadenGridScreen
import com.vabxsen.caden.ui.components.EmptyLine
import com.vabxsen.caden.ui.components.ScreenHeader
import com.vabxsen.caden.ui.components.markerColor
import com.vabxsen.caden.ui.components.tileLabelRes
import com.vabxsen.caden.ui.components.typeListEmptyRes
import com.vabxsen.caden.ui.components.typeListNoneRes
import com.vabxsen.caden.ui.library.FileActionsSheet
import com.vabxsen.caden.ui.library.LibraryFileUi
import com.vabxsen.caden.ui.library.LibrarySort
import com.vabxsen.caden.ui.library.PhoneAccessPrompt
import com.vabxsen.caden.ui.library.libraryFileCards
import com.vabxsen.caden.ui.theme.CadenShapes
import com.vabxsen.caden.ui.theme.CadenTheme

/**
 * Type list (PDFs / Word / Excel): every file of that type on the phone as preview cards, and a sort menu. Until the
 * user allows Caden to see them all, a card offers that, and the list holds the files Caden knows, with "Find more".
 */
@Composable
fun TypeListScreen(
    onBack: () -> Unit,
    onFindMore: (FileKind) -> Unit,
    onOpen: (LibraryFileUi) -> Unit,
    onMessage: (String) -> Unit,
    viewModel: TypeListViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val kind = state.kind
    var selected by remember { mutableStateOf<LibraryFileUi?>(null) }
    // Back from the system settings, or from an app that added or deleted files.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    // Lazy: a phone can hold thousands of files of one type.
    CadenGridScreen {
        item(key = "header", span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
            ScreenHeader(
                title = stringResource(kind.tileLabelRes),
                onBack = onBack,
                dotColor = kind.markerColor(),
                actions = {
                    if (state.files.size > 1) SortMenu(state.sort, viewModel::setSort)
                },
            )
        }
        if (!state.phoneAccess) {
            item(key = "phone-access", span = { GridItemSpan(maxLineSpan) }, contentType = "prompt") {
                PhoneAccessPrompt(onAnswered = viewModel::refresh, onMessage = onMessage)
            }
        }
        if (state.loaded && state.files.isEmpty()) {
            item(key = "empty", span = { GridItemSpan(maxLineSpan) }, contentType = "empty") {
                EmptyLine(stringResource(if (state.phoneAccess) kind.typeListNoneRes else kind.typeListEmptyRes))
            }
        }
        libraryFileCards(files = state.files, onOpen = onOpen, onLongPress = { selected = it }, withSize = true)
        // With access there is nothing more to find on the phone; cloud files are under Open file on Home.
        if (!state.phoneAccess) {
            item(key = "find-more", span = { GridItemSpan(maxLineSpan) }, contentType = "button") {
                CadenButton(
                    text = stringResource(R.string.type_list_find_more),
                    icon = R.drawable.ic_search,
                    onClick = { onFindMore(kind) },
                )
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

@Composable
private fun SortMenu(current: LibrarySort, onSelect: (LibrarySort) -> Unit) {
    val colors = CadenTheme.colors
    var expanded by remember { mutableStateOf(false) }
    Box {
        CadenIconButton(
            icon = R.drawable.ic_sort,
            contentDescription = stringResource(R.string.sort_description, stringResource(current.labelRes)),
            onClick = { expanded = true },
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = CadenShapes.Menu,
            containerColor = colors.surface,
        ) {
            LibrarySort.entries.forEach { order ->
                val isCurrent = order == current
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(order.labelRes),
                            style = CadenTheme.type.body,
                            color = if (isCurrent) colors.accent else colors.textPrimary,
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelect(order)
                    },
                    modifier = Modifier.semantics { this.selected = isCurrent },
                )
            }
        }
    }
}

private val LibrarySort.labelRes: Int
    get() = when (this) {
        LibrarySort.RECENT -> R.string.sort_recent
        LibrarySort.NAME -> R.string.sort_name
        LibrarySort.SIZE -> R.string.sort_size
    }
