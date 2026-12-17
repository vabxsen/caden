package com.vabxsen.caden.viewer.office

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.vabxsen.caden.R
import com.vabxsen.caden.ui.components.CadenIconButton
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenTheme
import com.vabxsen.caden.viewer.viewerInsets
import kotlin.math.roundToInt

/**
 * The EPUB reader's bottom controls, shown with the top bar: the chapter being read and how far through the
 * book, then Chapters, Dark page and Share. [onShare] is null when the file can't be shared.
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
) {
    val colors = CadenTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.background)
            .windowInsetsPadding(viewerInsets().only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            .padding(horizontal = CadenDimens.ScreenHorizontal, vertical = CadenDimens.ControlsVerticalPadding),
        verticalArrangement = Arrangement.spacedBy(CadenDimens.ControlsGap),
    ) {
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
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CadenIconButton(
                icon = R.drawable.ic_list,
                contentDescription = stringResource(R.string.epub_chapters),
                onClick = onChapters,
            )
            CadenIconButton(
                icon = R.drawable.ic_moon,
                contentDescription = stringResource(if (darkPage) R.string.pdf_dark_page_off else R.string.pdf_dark_page_on),
                onClick = onToggleDark,
                tint = if (darkPage) colors.accent else colors.textPrimary,
            )
            if (onShare != null) {
                CadenIconButton(
                    icon = R.drawable.ic_share,
                    contentDescription = stringResource(R.string.viewer_share),
                    onClick = onShare,
                )
            }
        }
    }
}
