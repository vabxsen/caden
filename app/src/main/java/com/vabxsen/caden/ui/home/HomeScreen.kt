package com.vabxsen.caden.ui.home

import androidx.activity.compose.BackHandler
import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vabxsen.caden.R
import com.vabxsen.caden.data.db.GrantedFolder
import com.vabxsen.caden.data.files.FileKind
import com.vabxsen.caden.data.files.Source
import com.vabxsen.caden.ui.browse.FoldersTab
import com.vabxsen.caden.ui.components.CadenIconButton
import com.vabxsen.caden.ui.components.EmptyLine
import com.vabxsen.caden.ui.components.LibraryTab
import com.vabxsen.caden.ui.components.LibraryTabs
import com.vabxsen.caden.ui.components.OpenFileButton
import com.vabxsen.caden.ui.components.SectionTitle
import com.vabxsen.caden.ui.components.TypeTiles
import com.vabxsen.caden.ui.components.Wordmark
import com.vabxsen.caden.ui.components.openFileButtonBottom
import com.vabxsen.caden.ui.library.FileActionsSheet
import com.vabxsen.caden.ui.library.LibraryFileUi
import com.vabxsen.caden.ui.library.LibraryTabGrid
import com.vabxsen.caden.ui.library.libraryFileCards
import com.vabxsen.caden.ui.starred.StarredTab
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenMotion
import com.vabxsen.caden.ui.theme.CadenTheme

/**
 * Home (direction C · Gallery): the wordmark with Search and Settings, then the Recent / Starred / Folders tabs,
 * and the Open file button bottom-right. Back on Starred or Folders returns to Recent.
 */
@Composable
fun HomeScreen(
    onOpenKind: (FileKind) -> Unit,
    onOpenFile: (Source?) -> Unit,
    onMakePdf: (camera: Boolean) -> Unit,
    onOpen: (LibraryFileUi) -> Unit,
    onOpenFolder: (GrantedFolder) -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    onMessage: (String) -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(LibraryTab.RECENT) }
    BackHandler(enabled = tab != LibraryTab.RECENT) { tab = LibraryTab.RECENT }
    // Hoisted so each tab keeps its place while another is shown.
    val recentGrid = rememberLazyGridState()
    val starredGrid = rememberLazyGridState()
    val foldersList = rememberLazyListState()
    val horizontalSafe = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)

    Box(
        Modifier
            .fillMaxSize()
            .background(CadenTheme.colors.background),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                // Outside the scrolling tabs, so their content is clipped below the status bar.
                .statusBarsPadding()
                .windowInsetsPadding(horizontalSafe),
        ) {
            Column(
                Modifier
                    .padding(horizontal = CadenDimens.ScreenHorizontal)
                    .padding(top = CadenDimens.ScreenTop),
            ) {
                HomeHeader(onSearch = onSearch, onSettings = onSettings)
                Spacer(Modifier.height(CadenDimens.TabRowTopGap))
                LibraryTabs(selected = tab, onSelect = { tab = it })
            }
            Crossfade(
                targetState = tab,
                modifier = Modifier.weight(1f),
                animationSpec = tween(CadenMotion.STANDARD_MS, easing = CadenMotion.StandardEasing),
                label = "libraryTab",
            ) { shown ->
                when (shown) {
                    LibraryTab.RECENT -> RecentTab(recentGrid, onOpenKind, onOpen, onMessage)
                    LibraryTab.STARRED -> StarredTab(starredGrid, onOpen, onMessage)
                    LibraryTab.FOLDERS -> FoldersTab(foldersList, onOpenFolder, onMessage)
                }
            }
        }
        OpenFileButton(
            onOpen = onOpenFile,
            onMakePdf = onMakePdf,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .windowInsetsPadding(horizontalSafe)
                .padding(end = CadenDimens.FabEdgeOffset, bottom = openFileButtonBottom()),
        )
    }
}

/** The Recent tab: the PDFs, Word and Excel tiles, then the files opened lately as preview cards. */
@Composable
private fun RecentTab(
    gridState: LazyGridState,
    onOpenKind: (FileKind) -> Unit,
    onOpen: (LibraryFileUi) -> Unit,
    onMessage: (String) -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // Android's "fully drawn" time for a cold start: the recent files are on screen.
    ReportDrawnWhen { state.loaded }
    var selected by remember { mutableStateOf<LibraryFileUi?>(null) }
    LibraryTabGrid(state = gridState) {
        item(key = "tiles", span = { GridItemSpan(maxLineSpan) }, contentType = "tiles") {
            TypeTiles(kinds = FileKind.tileKinds, onOpenKind = onOpenKind)
        }
        item(key = "title", span = { GridItemSpan(maxLineSpan) }, contentType = "title") {
            SectionTitle(
                text = stringResource(R.string.home_opened_lately),
                modifier = Modifier.padding(top = CadenDimens.GridRowGap - CadenDimens.TileGap),
            )
        }
        when {
            !state.loaded -> Unit
            state.recents.isEmpty() -> item(key = "empty", span = { GridItemSpan(maxLineSpan) }, contentType = "empty") {
                EmptyLine(stringResource(R.string.recent_empty))
            }
            else -> libraryFileCards(files = state.recents, onOpen = onOpen, onLongPress = { selected = it })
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
private fun HomeHeader(onSearch: () -> Unit, onSettings: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Wordmark(Modifier.weight(1f))
        CadenIconButton(
            icon = R.drawable.ic_search,
            contentDescription = stringResource(R.string.action_search),
            onClick = onSearch,
        )
        Spacer(Modifier.width(CadenDimens.ChipGap))
        CadenIconButton(
            icon = R.drawable.ic_settings,
            contentDescription = stringResource(R.string.action_settings),
            onClick = onSettings,
        )
    }
}
