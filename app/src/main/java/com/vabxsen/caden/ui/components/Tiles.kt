package com.vabxsen.caden.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import com.vabxsen.caden.R
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenMotion
import com.vabxsen.caden.ui.theme.CadenShapes
import com.vabxsen.caden.ui.theme.CadenTheme

/** Colour-coded file-type tile: icon top-left, label bottom-left. */
@Composable
fun FileTypeTile(
    label: String,
    @DrawableRes icon: Int,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PressableTile(
        onClick = onClick,
        modifier = modifier,
        surface = Modifier.background(containerColor),
    ) {
        TileContent(label = label, icon = icon, color = contentColor)
    }
}

/** Transparent tile with a 1.5 dp dashed border and a plus icon. */
@Composable
fun OpenFileTile(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CadenTheme.colors
    PressableTile(
        onClick = onClick,
        modifier = modifier,
        surface = Modifier.dashedRoundBorder(
            color = colors.borderDashed,
            width = CadenDimens.DashedBorderWidth,
            radius = CadenDimens.TileRadius,
            dash = CadenDimens.DashLength,
            gap = CadenDimens.DashGap,
        ),
    ) {
        TileContent(label = label, icon = R.drawable.ic_plus, color = colors.textPrimary)
    }
}

@Composable
private fun ColumnScope.TileContent(label: String, @DrawableRes icon: Int, color: Color) {
    Icon(
        painter = painterResource(icon),
        contentDescription = null,
        modifier = Modifier.size(CadenDimens.TileIcon),
        tint = color,
    )
    Spacer(Modifier.height(CadenDimens.TileGap))
    Text(text = label, style = CadenTheme.type.tileLabel, color = color)
}

/**
 * Tile frame: at least 120 dp tall (grows with large fonts instead of cutting text) and
 * scales to 0.97 while pressed.
 */
@Composable
private fun PressableTile(
    onClick: () -> Unit,
    modifier: Modifier,
    surface: Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) CadenMotion.PRESSED_SCALE else 1f,
        animationSpec = tween(CadenMotion.FAST_MS, easing = CadenMotion.StandardEasing),
        label = "tilePressScale",
    )
    Column(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .heightIn(min = CadenDimens.TileHeight)
            .clip(CadenShapes.Tile)
            .then(surface)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(),
                role = Role.Button,
                onClick = onClick,
            )
            .padding(CadenDimens.TilePadding),
        verticalArrangement = Arrangement.SpaceBetween,
        content = content,
    )
}

private fun Modifier.dashedRoundBorder(
    color: Color,
    width: Dp,
    radius: Dp,
    dash: Dp,
    gap: Dp,
): Modifier = drawBehind {
    val strokePx = width.toPx()
    val inset = strokePx / 2f
    drawRoundRect(
        color = color,
        topLeft = Offset(inset, inset),
        size = Size(size.width - strokePx, size.height - strokePx),
        cornerRadius = CornerRadius(radius.toPx() - inset),
        style = Stroke(
            width = strokePx,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash.toPx(), gap.toPx())),
        ),
    )
}
