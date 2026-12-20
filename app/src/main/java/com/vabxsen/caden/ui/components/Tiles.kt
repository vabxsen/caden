package com.vabxsen.caden.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import com.vabxsen.caden.data.files.FileKind
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenMotion
import com.vabxsen.caden.ui.theme.CadenShapes
import com.vabxsen.caden.ui.theme.CadenTheme

/**
 * Home's type tiles, PDFs, Word and Excel, three across. When a label wouldn't fit beside its icon (a large font
 * size, a narrow screen, a long translation) they stack as full-width rows instead of cutting text.
 */
@Composable
fun TypeTiles(kinds: List<FileKind>, onOpenKind: (FileKind) -> Unit, modifier: Modifier = Modifier) {
    val labels = kinds.map { stringResource(it.tileLabelRes) }
    val measurer = rememberTextMeasurer()
    val style = CadenTheme.type.tileLabel
    val density = LocalDensity.current
    val widest = with(density) {
        labels.maxOfOrNull { measurer.measure(it, style, maxLines = 1).size.width }?.toDp() ?: CadenDimens.TileIcon
    }
    // Padding either side, the label, the gap and the icon.
    val needed = CadenDimens.TileHorizontalPadding * 2 + widest + CadenDimens.TileIconGap + CadenDimens.TileIcon
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val across = (maxWidth - CadenDimens.TileGap * (kinds.size - 1)) / kinds.size
        if (across >= needed) {
            // IntrinsicSize.Min keeps the three the same height when one grows.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(CadenDimens.TileGap),
            ) {
                kinds.forEachIndexed { i, kind ->
                    KindTile(kind, labels[i], onOpenKind, Modifier.weight(1f).fillMaxHeight())
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(CadenDimens.TileGap)) {
                kinds.forEachIndexed { i, kind -> KindTile(kind, labels[i], onOpenKind, Modifier.fillMaxWidth()) }
            }
        }
    }
}

@Composable
private fun KindTile(kind: FileKind, label: String, onOpenKind: (FileKind) -> Unit, modifier: Modifier) {
    FileTypeTile(
        label = label,
        icon = kind.iconRes,
        containerColor = kind.tileColor(),
        contentColor = kind.onTileColor(),
        onClick = { onOpenKind(kind) },
        modifier = modifier,
    )
}

/**
 * A colour-coded type tile: label left, icon right, at least 64 dp tall (it grows with large fonts). Scales to
 * 0.97 while pressed.
 */
@Composable
fun FileTypeTile(
    label: String,
    @DrawableRes icon: Int,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) CadenMotion.PRESSED_SCALE else 1f,
        animationSpec = tween(CadenMotion.FAST_MS, easing = CadenMotion.StandardEasing),
        label = "tilePressScale",
    )
    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .heightIn(min = CadenDimens.TileHeight)
            .clip(CadenShapes.Tile)
            .background(containerColor)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(),
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = CadenDimens.TileHorizontalPadding, vertical = CadenDimens.TileVerticalPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, style = CadenTheme.type.tileLabel, color = contentColor, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(CadenDimens.TileIconGap))
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            modifier = Modifier.size(CadenDimens.TileIcon),
            tint = contentColor,
        )
    }
}
