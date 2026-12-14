package com.vabxsen.caden.ui.browse

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vabxsen.caden.R
import com.vabxsen.caden.data.files.FileKind
import com.vabxsen.caden.ui.components.CadenButton
import com.vabxsen.caden.ui.components.CadenIconButton
import com.vabxsen.caden.ui.components.CadenListScreen
import com.vabxsen.caden.ui.components.EmptyLine
import com.vabxsen.caden.ui.components.ScreenHeader
import com.vabxsen.caden.ui.components.markerColor
import com.vabxsen.caden.ui.components.tileLabelRes
import com.vabxsen.caden.ui.components.typeListEmptyRes
import com.vabxsen.caden.ui.library.FileActionsSheet
import com.vabxsen.caden.ui.library.LibraryFileRow
import com.vabxsen.caden.ui.library.LibraryFileUi
import com.vabxsen.caden.ui.library.LibrarySort
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenShapes
import com.vabxsen.caden.ui.theme.CadenTheme

/** Type list (PDFs / Word / Excel): every known file of that type, a sort menu, and "Find more". */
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
    // Lazy: with granted folders a type list can run to thousands of files.
    CadenListScreen {
        item(key = "header", contentType = "header") {
            ScreenHeader(
                title = stringResource(kind.tileLabelRes),
                onBack = onBack,
                dotColor = kind.markerColor(),
                actions = {
                    if (state.files.size > 1) SortMenu(state.sort, viewModel::setSort)
                },
            )
            Spacer(Modifier.height(CadenDimens.SectionGap))
        }
        if (state.loaded && state.files.isEmpty()) {
            item(key = "empty", contentType = "empty") { EmptyLine(stringResource(kind.typeListEmptyRes)) }
        }
        items(state.files, key = { it.uri }, contentType = { "file" }) { file ->
            LibraryFileRow(
                file = file,
                onOpen = onOpen,
                onLongPress = { selected = it },
                withSize = true,
                modifier = Modifier.padding(bottom = CadenDimens.RowGap),
            )
        }
        item(key = "find-more", contentType = "button") {
            Spacer(Modifier.height(CadenDimens.SectionGap))
            CadenButton(
                text = stringResource(R.string.type_list_find_more),
                icon = R.drawable.ic_search,
                onClick = { onFindMore(kind) },
            )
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
