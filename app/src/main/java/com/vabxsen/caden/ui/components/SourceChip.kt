package com.vabxsen.caden.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenShapes
import com.vabxsen.caden.ui.theme.CadenTheme

/**
 * Source chip: drawn 40 dp tall, but the touch target is 44 dp (2 dp of invisible padding above
 * and below), so it meets the 44 dp minimum without changing the look.
 */
@Composable
fun SourceChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CadenTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val touchPadding = (CadenDimens.MinTouchTarget - CadenDimens.ChipHeight) / 2
    Box(
        modifier = modifier
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(vertical = touchPadding),
    ) {
        Box(
            modifier = Modifier
                .heightIn(min = CadenDimens.ChipHeight)
                .clip(CadenShapes.Chip)
                .background(colors.surface)
                .indication(interactionSource, ripple())
                .padding(horizontal = CadenDimens.ChipHorizontalPadding, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = CadenTheme.type.chipLabel,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
