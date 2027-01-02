package com.vabxsen.caden.ui.components

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import com.vabxsen.caden.R
import com.vabxsen.caden.data.files.Source
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenShapes
import com.vabxsen.caden.ui.theme.CadenTheme

/**
 * Home's "Open file" button, in ink at the bottom-right. It opens a menu: Any file, then the places the system
 * picker can start in (Downloads, WhatsApp, Telegram, Drive), then Make a PDF. [onOpen] gets null for Any file;
 * [onMakePdf] gets true for With the camera.
 */
@Composable
fun OpenFileButton(onOpen: (Source?) -> Unit, onMakePdf: (camera: Boolean) -> Unit, modifier: Modifier = Modifier) {
    val colors = CadenTheme.colors
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(
            modifier = Modifier
                .shadow(CadenDimens.FabElevation, CadenShapes.Fab)
                .clip(CadenShapes.Fab)
                .background(colors.ink)
                .clickable(role = Role.Button, onClick = { expanded = true })
                .heightIn(min = CadenDimens.FabHeight)
                .padding(start = CadenDimens.FabStartPadding, end = CadenDimens.FabEndPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_plus),
                contentDescription = null,
                modifier = Modifier.size(CadenDimens.FabIcon),
                tint = colors.onInk,
            )
            Spacer(Modifier.width(CadenDimens.FabIconGap))
            Text(text = stringResource(R.string.tile_open_file), style = CadenTheme.type.button, color = colors.onInk)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = CadenShapes.Menu,
            containerColor = colors.menu,
        ) {
            OpenFileItem(R.drawable.ic_file, R.string.open_file_any) {
                expanded = false
                onOpen(null)
            }
            Source.entries.forEach { source ->
                OpenFileItem(source.iconRes, source.labelRes) {
                    expanded = false
                    onOpen(source)
                }
            }
            HorizontalDivider(
                modifier = Modifier.padding(vertical = CadenDimens.LabelGap),
                color = colors.border,
            )
            SectionLabel(
                text = stringResource(R.string.make_a_pdf),
                modifier = Modifier.padding(horizontal = CadenDimens.MenuItemPadding, vertical = CadenDimens.LabelGap),
            )
            OpenFileItem(R.drawable.ic_image, R.string.make_from_photos) {
                expanded = false
                onMakePdf(false)
            }
            OpenFileItem(R.drawable.ic_camera, R.string.make_with_camera) {
                expanded = false
                onMakePdf(true)
            }
        }
    }
}

@Composable
private fun OpenFileItem(@DrawableRes icon: Int, @StringRes label: Int, onClick: () -> Unit) {
    val colors = CadenTheme.colors
    DropdownMenuItem(
        text = { Text(text = stringResource(label), style = CadenTheme.type.body, color = colors.textPrimary) },
        leadingIcon = {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                modifier = Modifier.size(CadenDimens.IconButtonIcon),
                tint = colors.accent,
            )
        },
        onClick = onClick,
    )
}

/** How far the Open file button sits above the bottom edge: 28 dp, but never on top of the navigation bar. */
@Composable
fun openFileButtonBottom(): Dp {
    val navBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    return maxOf(CadenDimens.FabBottomOffset, navBar + CadenDimens.FabNavBarGap)
}

@get:DrawableRes
private val Source.iconRes: Int
    get() = if (this == Source.DOWNLOADS) R.drawable.ic_download else R.drawable.ic_folder

@get:StringRes
val Source.labelRes: Int
    get() = when (this) {
        Source.DOWNLOADS -> R.string.source_downloads
        Source.WHATSAPP -> R.string.source_whatsapp
        Source.TELEGRAM -> R.string.source_telegram
        Source.DRIVE -> R.string.source_drive
    }
