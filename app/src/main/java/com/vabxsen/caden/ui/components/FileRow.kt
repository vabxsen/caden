package com.vabxsen.caden.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.vabxsen.caden.R
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenTheme

/** File row: the type's icon, then name and a metadata line (one line each). */
@Composable
fun FileRow(
    name: String,
    detail: String,
    @DrawableRes icon: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
) {
    val colors = CadenTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = CadenDimens.RowHeight)
            .combinedClickable(
                role = Role.Button,
                onLongClick = onLongClick,
                onClick = onClick,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            modifier = Modifier.size(CadenDimens.RowIcon),
            tint = colors.accent,
        )
        Spacer(Modifier.width(CadenDimens.RowIconToText))
        Column(Modifier.weight(1f)) {
            Text(
                text = name,
                style = CadenTheme.type.fileName,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = detail,
                style = CadenTheme.type.metadata,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Folder row: a folder icon where a file has its type's icon, then the name and an optional line under it.
 * The chevron says it opens a list.
 */
@Composable
fun FolderRow(
    name: String,
    detail: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
) {
    val colors = CadenTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = CadenDimens.RowHeight)
            .combinedClickable(
                role = Role.Button,
                onLongClick = onLongClick,
                onClick = onClick,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_folder),
            contentDescription = null,
            modifier = Modifier.size(CadenDimens.RowIcon),
            tint = colors.accent,
        )
        Spacer(Modifier.width(CadenDimens.RowIconToText))
        Column(Modifier.weight(1f)) {
            Text(
                text = name,
                style = CadenTheme.type.fileName,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (detail != null) {
                Text(
                    text = detail,
                    style = CadenTheme.type.metadata,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(
            painter = painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            modifier = Modifier.size(CadenDimens.IconButtonIcon),
            tint = colors.textSecondary,
        )
    }
}
