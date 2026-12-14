package com.vabxsen.caden.ui.library

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.net.toUri
import com.vabxsen.caden.R
import com.vabxsen.caden.ui.components.FileRow
import com.vabxsen.caden.ui.components.markerColor
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenTheme
import com.vabxsen.caden.viewer.ViewerIntents

/** Library files as rows: tap opens, long-press asks for the actions sheet. */
@Composable
fun LibraryFileList(
    files: List<LibraryFileUi>,
    onOpen: (LibraryFileUi) -> Unit,
    onLongPress: (LibraryFileUi) -> Unit,
    modifier: Modifier = Modifier,
    withSize: Boolean = false,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(CadenDimens.RowGap)) {
        files.forEach { file -> LibraryFileRow(file, onOpen, onLongPress, withSize = withSize) }
    }
}

/** One library file: tap opens, long-press asks for the actions sheet. For lazy lists. */
@Composable
fun LibraryFileRow(
    file: LibraryFileUi,
    onOpen: (LibraryFileUi) -> Unit,
    onLongPress: (LibraryFileUi) -> Unit,
    modifier: Modifier = Modifier,
    withSize: Boolean = false,
) {
    FileRow(
        name = file.name,
        detail = libraryDetail(file, withSize),
        markerColor = file.kind.markerColor(),
        onClick = { onOpen(file) },
        onLongClick = { onLongPress(file) },
        modifier = modifier,
    )
}

/**
 * The long-press sheet: Star/Unstar, Share, Open with another app, Remove from recents (only for files
 * still in Recents). [onMessage] shows a snackbar when no app can take the file.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileActionsSheet(
    file: LibraryFileUi,
    onDismiss: () -> Unit,
    onToggleStar: () -> Unit,
    onRemoveFromRecents: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val colors = CadenTheme.colors
    val context = LocalContext.current
    val shareTitle = stringResource(R.string.viewer_share)
    val cantShare = stringResource(R.string.viewer_cant_share)
    val noOtherApp = stringResource(R.string.viewer_no_other_app)
    val mimeType = file.kind.mimeTypes.first()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        contentColor = colors.textPrimary,
        dragHandle = { BottomSheetDefaults.DragHandle(color = colors.borderDashed) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = CadenDimens.SheetBottomPadding),
        ) {
            Text(
                text = file.name,
                style = CadenTheme.type.fileName,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(horizontal = CadenDimens.ScreenHorizontal)
                    .padding(bottom = CadenDimens.LabelGap),
            )
            if (file.inLibrary) SheetAction(
                icon = if (file.starred) R.drawable.ic_star_filled else R.drawable.ic_star,
                label = stringResource(if (file.starred) R.string.action_unstar else R.string.action_star),
            ) {
                onDismiss()
                onToggleStar()
            }
            SheetAction(R.drawable.ic_share, shareTitle) {
                onDismiss()
                if (!ViewerIntents.share(context, file.uri.toUri(), mimeType, shareTitle)) onMessage(cantShare)
            }
            SheetAction(R.drawable.ic_open_external, stringResource(R.string.viewer_open_with)) {
                onDismiss()
                if (!ViewerIntents.openWithAnotherApp(context, file.uri.toUri(), mimeType)) onMessage(noOtherApp)
            }
            if (file.inRecents) {
                SheetAction(R.drawable.ic_x, stringResource(R.string.action_remove_from_recents)) {
                    onDismiss()
                    onRemoveFromRecents()
                }
            }
        }
    }
}

/** One full-width action in a bottom sheet: icon and label. */
@Composable
internal fun SheetAction(@DrawableRes icon: Int, label: String, onClick: () -> Unit) {
    val colors = CadenTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = CadenDimens.SheetRowHeight)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = CadenDimens.ScreenHorizontal),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            modifier = Modifier.size(CadenDimens.IconButtonIcon),
            tint = colors.textPrimary,
        )
        Spacer(Modifier.width(CadenDimens.RowBarToText))
        Text(text = label, style = CadenTheme.type.body, color = colors.textPrimary)
    }
}
