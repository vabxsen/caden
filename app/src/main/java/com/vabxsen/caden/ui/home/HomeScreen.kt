package com.vabxsen.caden.ui.home

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vabxsen.caden.R
import com.vabxsen.caden.data.files.FileKind
import com.vabxsen.caden.data.files.Source
import com.vabxsen.caden.ui.components.CadenIconButton
import com.vabxsen.caden.ui.components.EmptyLine
import com.vabxsen.caden.ui.components.FileTypeTile
import com.vabxsen.caden.ui.components.OpenFileTile
import com.vabxsen.caden.ui.components.SectionLabel
import com.vabxsen.caden.ui.components.SourceChip
import com.vabxsen.caden.ui.components.Wordmark
import com.vabxsen.caden.ui.library.FileActionsSheet
import com.vabxsen.caden.ui.library.LibraryFileList
import com.vabxsen.caden.ui.library.LibraryFileUi
import com.vabxsen.caden.ui.components.iconRes
import com.vabxsen.caden.ui.components.markerColor
import com.vabxsen.caden.ui.components.onMarkerColor
import com.vabxsen.caden.ui.components.tileLabelRes
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenTheme

@Composable
fun HomeScreen(
    onOpenKind: (FileKind) -> Unit,
    onOpenFile: () -> Unit,
    onOpenSource: (Source) -> Unit,
    onOpenRecent: (LibraryFileUi) -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    onMessage: (String) -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<LibraryFileUi?>(null) }
    HomeContent(
        state = state,
        onOpenKind = onOpenKind,
        onOpenFile = onOpenFile,
        onOpenSource = onOpenSource,
        onOpenRecent = onOpenRecent,
        onLongPressRecent = { selected = it },
        onSearch = onSearch,
        onSettings = onSettings,
    )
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomeContent(
    state: HomeUiState,
    onOpenKind: (FileKind) -> Unit,
    onOpenFile: () -> Unit,
    onOpenSource: (Source) -> Unit,
    onOpenRecent: (LibraryFileUi) -> Unit,
    onLongPressRecent: (LibraryFileUi) -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
) {
    val chipTouchPadding = (CadenDimens.MinTouchTarget - CadenDimens.ChipHeight) / 2
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CadenTheme.colors.background)
            // Outside the scroll, so scrolled content is clipped below the status bar and the bar keeps the
            // background colour.
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .padding(horizontal = CadenDimens.ScreenHorizontal)
            .padding(top = CadenDimens.ScreenTop),
    ) {
        HomeHeader(onSearch = onSearch, onSettings = onSettings)

        Spacer(Modifier.height(CadenDimens.SectionGap))
        TileGrid(onOpenKind = onOpenKind, onOpenFile = onOpenFile)

        Spacer(Modifier.height(CadenDimens.SectionGap))
        SectionLabel(stringResource(R.string.section_sources))
        // Chips carry invisible touch padding, so subtract it to keep the visible gap.
        Spacer(Modifier.height(CadenDimens.LabelGap - chipTouchPadding))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(CadenDimens.ChipGap),
            verticalArrangement = Arrangement.spacedBy(CadenDimens.ChipGap - chipTouchPadding * 2),
        ) {
            Source.entries.forEach { source ->
                SourceChip(
                    label = stringResource(source.labelRes),
                    onClick = { onOpenSource(source) },
                )
            }
        }

        Spacer(Modifier.height(CadenDimens.SectionGap - chipTouchPadding))
        SectionLabel(stringResource(R.string.section_recent))
        Spacer(Modifier.height(CadenDimens.LabelGap))
        when {
            !state.loaded -> Unit
            state.recents.isEmpty() -> EmptyLine(stringResource(R.string.recent_empty))
            else -> LibraryFileList(
                files = state.recents,
                onOpen = onOpenRecent,
                onLongPress = onLongPressRecent,
            )
        }

        // Keep the last item clear of the floating nav and the system navigation bar.
        Spacer(Modifier.height(CadenDimens.NavClearance))
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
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

@Composable
private fun TileGrid(onOpenKind: (FileKind) -> Unit, onOpenFile: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(CadenDimens.TileGap)) {
        // IntrinsicSize.Min keeps both tiles in a row the same height when one grows.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(CadenDimens.TileGap),
        ) {
            KindTile(FileKind.PDF, onOpenKind, Modifier.weight(1f).fillMaxHeight())
            KindTile(FileKind.DOCX, onOpenKind, Modifier.weight(1f).fillMaxHeight())
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(CadenDimens.TileGap),
        ) {
            KindTile(FileKind.XLSX, onOpenKind, Modifier.weight(1f).fillMaxHeight())
            OpenFileTile(
                label = stringResource(R.string.tile_open_file),
                onClick = onOpenFile,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun KindTile(kind: FileKind, onOpenKind: (FileKind) -> Unit, modifier: Modifier) {
    FileTypeTile(
        label = stringResource(kind.tileLabelRes),
        icon = kind.iconRes,
        containerColor = kind.markerColor(),
        contentColor = kind.onMarkerColor(),
        onClick = { onOpenKind(kind) },
        modifier = modifier,
    )
}

@get:StringRes
private val Source.labelRes: Int
    get() = when (this) {
        Source.DOWNLOADS -> R.string.source_downloads
        Source.WHATSAPP -> R.string.source_whatsapp
        Source.TELEGRAM -> R.string.source_telegram
        Source.DRIVE -> R.string.source_drive
    }
