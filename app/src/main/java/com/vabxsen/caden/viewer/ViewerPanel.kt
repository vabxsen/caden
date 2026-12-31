package com.vabxsen.caden.viewer

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenMotion
import com.vabxsen.caden.ui.theme.CadenShapes
import com.vabxsen.caden.ui.theme.CadenTheme

/**
 * A panel along the foot of the viewer (direction C): `surface`, top corners rounded, a soft shadow above. Its
 * content stays clear of the navigation bar; [onContentHeight] gets its height without that inset, so the pages and
 * the snackbar can keep clear of it. Touches on it never reach the pages underneath.
 */
@Composable
internal fun ViewerPanel(
    modifier: Modifier = Modifier,
    onContentHeight: ((Dp) -> Unit)? = null,
    verticalPadding: Dp = CadenDimens.PanelVerticalPadding,
    content: @Composable ColumnScope.() -> Unit,
) {
    val density = LocalDensity.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(CadenDimens.PanelElevation, CadenShapes.Panel)
            .background(CadenTheme.colors.surface)
            .pointerInput(Unit) {
                // Holds every touch that lands on the panel, so a tap between its controls doesn't hit the page.
                awaitPointerEventScope {
                    while (true) awaitPointerEvent()
                }
            }
            .windowInsetsPadding(viewerInsets().only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            .then(
                if (onContentHeight != null) {
                    Modifier.onSizeChanged { onContentHeight(with(density) { it.height.toDp() }) }
                } else {
                    Modifier
                },
            )
            .padding(horizontal = CadenDimens.ScreenHorizontal, vertical = verticalPadding),
        verticalArrangement = Arrangement.spacedBy(CadenDimens.PanelGap),
        content = content,
    )
}

/** Whether the window is too low for a tall panel: a phone on its side, or a small half of a split screen. */
@Composable
internal fun rememberShortWindow(): Boolean {
    val height = LocalWindowInfo.current.containerSize.height
    val density = LocalDensity.current
    return remember(height, density) { with(density) { height.toDp() } < CadenDimens.ShortWindowHeight }
}

/** How a panel tile behaves: a plain button, an on/off switch, or one choice of several. */
internal enum class TileRole { ACTION, TOGGLE, CHOICE }

/** One labelled tile in a panel. [on] fills it with ink (a chosen tool, Dark page on). */
@Immutable
internal class PanelTileSpec(
    @param:DrawableRes val icon: Int,
    val label: String,
    val onClick: () -> Unit,
    val on: Boolean = false,
    val role: TileRole = TileRole.ACTION,
    /** An [TileRole.ACTION] tile that can't be used now stays in its place, greyed out. */
    val enabled: Boolean = true,
)

/**
 * Labelled tiles side by side, all the same width. A row that doesn't fit (larger text, a narrow window) wraps onto
 * more rows rather than cutting the labels short.
 */
@Composable
internal fun PanelTiles(tiles: List<PanelTileSpec>, modifier: Modifier = Modifier) {
    if (tiles.isEmpty()) return
    val fontScale = LocalDensity.current.fontScale
    val group = if (tiles.any { it.role == TileRole.CHOICE }) Modifier.selectableGroup() else Modifier
    BoxWithConstraints(modifier.fillMaxWidth().then(group)) {
        val gap = CadenDimens.PanelTileGap
        val minWidth = CadenDimens.PanelTileMinWidth * fontScale.coerceAtLeast(1f)
        val perRow = ((maxWidth + gap) / (minWidth + gap)).toInt().coerceIn(1, tiles.size)
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            tiles.chunked(perRow).forEach { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                ) {
                    row.forEach { tile ->
                        PanelTile(
                            tile = tile,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                    }
                    repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun PanelTile(tile: PanelTileSpec, modifier: Modifier = Modifier) {
    val colors = CadenTheme.colors
    val fill by animateColorAsState(
        targetValue = if (tile.on) colors.textPrimary else colors.background,
        animationSpec = tween(CadenMotion.FAST_MS, easing = CadenMotion.StandardEasing),
        label = "tileFill",
    )
    val ink by animateColorAsState(
        targetValue = when {
            tile.on -> colors.onInk
            tile.enabled -> colors.textPrimary
            else -> colors.borderDashed
        },
        animationSpec = tween(CadenMotion.FAST_MS, easing = CadenMotion.StandardEasing),
        label = "tileInk",
    )
    val interaction = when (tile.role) {
        TileRole.ACTION -> Modifier.clickable(enabled = tile.enabled, role = Role.Button, onClick = tile.onClick)
        TileRole.TOGGLE -> Modifier.toggleable(value = tile.on, role = Role.Switch, onValueChange = { tile.onClick() })
        TileRole.CHOICE -> Modifier.selectable(selected = tile.on, role = Role.RadioButton, onClick = tile.onClick)
    }
    Column(
        modifier = modifier
            .heightIn(min = CadenDimens.PanelTileHeight)
            .clip(CadenShapes.PanelTile)
            .background(fill)
            .then(interaction)
            .padding(CadenDimens.PanelTilePadding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(CadenDimens.PanelTileIconGap, Alignment.CenterVertically),
    ) {
        Icon(
            painter = painterResource(tile.icon),
            contentDescription = null,
            modifier = Modifier.size(CadenDimens.PanelTileIcon),
            tint = ink,
        )
        Text(
            text = tile.label,
            style = CadenTheme.type.toolLabel,
            color = ink,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * A wide button in a panel (Done, Place): [ink] for the one that finishes the job, else on `background`. Its
 * label is at least [CadenDimens.PanelButtonHeight] tall.
 */
@Composable
internal fun PanelButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    ink: Boolean = false,
) {
    val colors = CadenTheme.colors
    val content = if (ink) colors.onInk else colors.textPrimary
    Row(
        modifier = modifier
            .heightIn(min = CadenDimens.PanelButtonHeight)
            .clip(CadenShapes.IconButton)
            .background(if (ink) colors.textPrimary else colors.background)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = CadenDimens.InkButtonPadding),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                modifier = Modifier.size(CadenDimens.IconButtonIcon),
                tint = content,
            )
            Spacer(Modifier.width(CadenDimens.LabelGap))
        }
        Text(text = text, style = CadenTheme.type.button, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
