package com.vabxsen.caden.ui.browse

import android.content.ActivityNotFoundException
import android.os.Build
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vabxsen.caden.R
import com.vabxsen.caden.data.db.GrantedFolder
import com.vabxsen.caden.ui.components.CadenButton
import com.vabxsen.caden.ui.components.CadenDialog
import com.vabxsen.caden.ui.components.CadenIconButton
import com.vabxsen.caden.ui.components.CadenListScreen
import com.vabxsen.caden.ui.components.EmptyLine
import com.vabxsen.caden.ui.components.FolderRow
import com.vabxsen.caden.ui.components.ScreenHeader
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenShapes
import com.vabxsen.caden.ui.theme.CadenTheme
import kotlinx.coroutines.launch

/**
 * Browse: folders added with "Add folder" (the system folder picker). Tap opens one; swipe or long-press
 * removes it, after a confirmation, and gives up Caden's access to it.
 */
@Composable
fun BrowseScreen(
    onOpenFolder: (GrantedFolder) -> Unit,
    onMessage: (String) -> Unit,
    viewModel: BrowseViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var removing by rememberSaveable { mutableStateOf<String?>(null) }
    val addFailed = stringResource(R.string.browse_add_failed)
    val restricted = stringResource(R.string.browse_tree_restricted)
    val pickerMissing = stringResource(R.string.picker_missing)
    LaunchedEffect(viewModel) {
        viewModel.notices.collect { notice ->
            when (notice) {
                BrowseNotice.ADD_FAILED -> onMessage(addFailed)
            }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        when {
            uri != null -> viewModel.add(uri)
            // The picker won't hand over Downloads or the storage root on Android 11+, so someone who tried
            // has to back out. Say why, once they do.
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> onMessage(restricted)
        }
    }
    val addFolder: () -> Unit = {
        try {
            picker.launch(null)
        } catch (_: ActivityNotFoundException) {
            onMessage(pickerMissing)
        }
    }

    CadenListScreen {
        item(key = "header", contentType = "header") {
            ScreenHeader(
                title = stringResource(R.string.nav_browse),
                actions = {
                    if (state.folders.isNotEmpty()) {
                        CadenIconButton(
                            icon = R.drawable.ic_folder_plus,
                            contentDescription = stringResource(R.string.browse_add_folder),
                            onClick = addFolder,
                        )
                    }
                },
            )
            Spacer(Modifier.height(CadenDimens.SectionGap))
        }
        if (state.loaded && state.folders.isEmpty()) {
            item(key = "empty", contentType = "empty") {
                EmptyLine(stringResource(R.string.browse_empty))
                Spacer(Modifier.height(CadenDimens.SectionGap))
                CadenButton(
                    text = stringResource(R.string.browse_add_folder),
                    icon = R.drawable.ic_folder_plus,
                    onClick = addFolder,
                )
            }
        }
        items(state.folders, key = { it.treeUri }, contentType = { "folder" }) { folder ->
            Box(Modifier.padding(bottom = CadenDimens.RowGap)) {
                SwipeToRemove(onRemove = { removing = folder.treeUri }) {
                    FolderRow(
                        name = folder.displayName,
                        detail = addedLabel(folder.addedAt),
                        onClick = { onOpenFolder(folder) },
                        onLongClick = { removing = folder.treeUri },
                    )
                }
            }
        }
    }

    val folder = state.folders.firstOrNull { it.treeUri == removing }
    if (folder != null) {
        CadenDialog(
            title = stringResource(R.string.browse_remove_title, folder.displayName),
            confirmLabel = stringResource(R.string.browse_remove_confirm),
            dismissLabel = stringResource(R.string.action_cancel),
            onConfirm = {
                removing = null
                viewModel.remove(folder)
            },
            onDismiss = { removing = null },
        ) {
            Text(
                text = stringResource(R.string.browse_remove_body),
                style = CadenTheme.type.body,
                color = CadenTheme.colors.textSecondary,
            )
        }
    }
}

/** A row that can be swiped away either way. It springs back: [onRemove] asks first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeToRemove(onRemove: () -> Unit, content: @Composable () -> Unit) {
    val colors = CadenTheme.colors
    val scope = rememberCoroutineScope()
    val state = rememberSwipeToDismissBoxState()
    SwipeToDismissBox(
        state = state,
        onDismiss = {
            onRemove()
            scope.launch { state.reset() }
        },
        backgroundContent = {
            val toEnd = state.dismissDirection == SwipeToDismissBoxValue.StartToEnd
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CadenShapes.Field)
                    .background(colors.surface)
                    .padding(horizontal = CadenDimens.ScreenHorizontal),
                contentAlignment = if (toEnd) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_x),
                    contentDescription = null,
                    modifier = Modifier.size(CadenDimens.IconButtonIcon),
                    tint = colors.textSecondary,
                )
            }
        },
    ) {
        Box(Modifier.background(colors.background)) { content() }
    }
}

@Composable
private fun addedLabel(addedAt: Long): String {
    val now = System.currentTimeMillis()
    val time = if (now - addedAt < DateUtils.MINUTE_IN_MILLIS) {
        stringResource(R.string.time_just_now)
    } else {
        DateUtils.getRelativeTimeSpanString(addedAt, now, DateUtils.MINUTE_IN_MILLIS).toString()
    }
    return stringResource(R.string.browse_added, time)
}
