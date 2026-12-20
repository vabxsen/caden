package com.vabxsen.caden.viewer.office

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.vabxsen.caden.R
import com.vabxsen.caden.viewer.PanelTileSpec
import com.vabxsen.caden.viewer.PanelTiles
import com.vabxsen.caden.viewer.TileRole
import com.vabxsen.caden.viewer.ViewerPanel
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenTheme
import kotlin.math.roundToInt

/**
 * The EPUB reader's bottom panel, shown with the top bar: the chapter being read and how far through the book, then
 * tiles for Chapters, Dark page and Share ([onShare], null when the file can't be shared). [onContentHeight] gets its
 * height above the navigation bar.
 */
@Composable
internal fun EpubControls(
    chapter: String?,
    progress: Float?,
    darkPage: Boolean,
    onChapters: () -> Unit,
    onToggleDark: () -> Unit,
    onShare: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onContentHeight: ((Dp) -> Unit)? = null,
) {
    val colors = CadenTheme.colors
    ViewerPanel(modifier = modifier, onContentHeight = onContentHeight) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = CadenDimens.MinTouchTarget),
            horizontalArrangement = Arrangement.spacedBy(CadenDimens.LabelGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = chapter.orEmpty(),
                style = CadenTheme.type.metadata,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (progress != null) {
                val percent = (progress * 100).roundToInt()
                val description = stringResource(R.string.epub_progress_description, percent)
                Text(
                    text = stringResource(R.string.epub_progress, percent),
                    style = CadenTheme.type.pageNumber,
                    color = colors.textSecondary,
                    maxLines = 1,
                    modifier = Modifier.semantics { contentDescription = description },
                )
            }
        }
        PanelTiles(
            listOfNotNull(
                PanelTileSpec(R.drawable.ic_list, stringResource(R.string.epub_chapters), onChapters),
                PanelTileSpec(
                    icon = R.drawable.ic_moon,
                    label = stringResource(R.string.pdf_dark_page_on),
                    onClick = onToggleDark,
                    on = darkPage,
                    role = TileRole.TOGGLE,
                ),
                onShare?.let { PanelTileSpec(R.drawable.ic_share, stringResource(R.string.viewer_share), it) },
            ),
        )
    }
}
