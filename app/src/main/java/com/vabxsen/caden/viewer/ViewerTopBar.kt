package com.vabxsen.caden.viewer

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.vabxsen.caden.R
import com.vabxsen.caden.data.files.FileKind
import com.vabxsen.caden.ui.components.CadenIconButton
import com.vabxsen.caden.ui.components.CadenInkButton
import com.vabxsen.caden.ui.components.FileTypeBadge
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenShapes
import com.vabxsen.caden.ui.theme.CadenTheme

/**
 * Insets the viewers stay clear of. They ignore whether the system bars are showing, so hiding them for
 * full-screen reading doesn't make the content jump.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun viewerInsets(): WindowInsets =
    WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout)

/** An entry in the viewer's More menu. */
internal class ViewerAction(
    val label: String,
    @param:DrawableRes val icon: Int,
    val onClick: () -> Unit,
)

/** The top bar's star button: shown once the file is in Caden's library. */
internal class ViewerStar(val starred: Boolean, val onToggle: () -> Unit)

/**
 * Shared viewer top bar: back, the type badge and file name (one line), then Save copy while marking up
 * ([onSaveCopy], ink), search where supported, star, and a More menu.
 */
@Composable
internal fun ViewerTopBar(
    title: String,
    kind: FileKind?,
    onBack: () -> Unit,
    onSearch: (() -> Unit)?,
    star: ViewerStar?,
    menu: List<ViewerAction>,
    modifier: Modifier = Modifier,
    onSaveCopy: (() -> Unit)? = null,
) {
    val colors = CadenTheme.colors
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
            contentDescription = stringResource(R.string.action_back),
            onClick = onBack,
        )
        Spacer(Modifier.width(CadenDimens.ViewerBarTitleGap))
        if (kind != null) {
            FileTypeBadge(kind)
            Spacer(Modifier.width(CadenDimens.ViewerBadgeGap))
        }
        Text(
            text = title,
            style = CadenTheme.type.fileName,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        if (onSaveCopy != null || onSearch != null || star != null || menu.isNotEmpty()) {
            Spacer(Modifier.width(CadenDimens.ViewerBarTitleGap))
        }
        if (onSaveCopy != null) {
            CadenInkButton(text = stringResource(R.string.save_copy_short), onClick = onSaveCopy)
            if (onSearch != null || star != null || menu.isNotEmpty()) Spacer(Modifier.width(CadenDimens.ViewerBarActionGap))
        }
        if (onSearch != null) {
            CadenIconButton(
                icon = R.drawable.ic_search,
                contentDescription = stringResource(R.string.viewer_search),
                onClick = onSearch,
            )
            if (star != null || menu.isNotEmpty()) Spacer(Modifier.width(CadenDimens.ViewerBarActionGap))
        }
        if (star != null) {
            CadenIconButton(
                icon = if (star.starred) R.drawable.ic_star_filled else R.drawable.ic_star,
                contentDescription = stringResource(if (star.starred) R.string.action_unstar else R.string.action_star),
                onClick = star.onToggle,
                tint = if (star.starred) colors.accent else colors.textPrimary,
            )
            if (menu.isNotEmpty()) Spacer(Modifier.width(CadenDimens.ViewerBarActionGap))
        }
        if (menu.isNotEmpty()) MoreMenu(menu)
    }
}

@Composable
private fun MoreMenu(actions: List<ViewerAction>) {
    val colors = CadenTheme.colors
    var expanded by remember { mutableStateOf(false) }
    Box {
        CadenIconButton(
            icon = R.drawable.ic_more,
            contentDescription = stringResource(R.string.viewer_more),
            onClick = { expanded = true },
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = CadenShapes.Menu,
            containerColor = colors.surface,
        ) {
            actions.forEach { action ->
                DropdownMenuItem(
                    text = { Text(action.label, style = CadenTheme.type.body) },
                    leadingIcon = {
                        Icon(
                            painter = painterResource(action.icon),
                            contentDescription = null,
                            modifier = Modifier.size(CadenDimens.IconButtonIcon),
                        )
                    },
                    onClick = {
                        expanded = false
                        action.onClick()
                    },
                    colors = MenuDefaults.itemColors(
                        textColor = colors.textPrimary,
                        leadingIconColor = colors.textPrimary,
                    ),
                )
            }
        }
    }
}
