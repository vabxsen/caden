package com.vabxsen.caden.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.vabxsen.caden.data.files.FileKind
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenShapes
import com.vabxsen.caden.ui.theme.CadenTheme

/**
 * "PDF", "XLSX"… on the bright type colour, on preview cards and in the viewer's top bar. [swapped] on a drawn book
 * cover, which is that colour already.
 */
@Composable
fun FileTypeBadge(kind: FileKind, modifier: Modifier = Modifier, swapped: Boolean = false) {
    val fill = if (swapped) kind.onTileColor() else kind.tileColor()
    val text = if (swapped) kind.tileColor() else kind.onTileColor()
    Box(
        modifier = modifier
            .heightIn(min = CadenDimens.BadgeHeight)
            .clip(CadenShapes.Badge)
            .background(fill)
            .padding(horizontal = CadenDimens.BadgeHorizontalPadding),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = kind.badgeLabel, style = CadenTheme.type.badge, color = text, maxLines = 1)
    }
}
