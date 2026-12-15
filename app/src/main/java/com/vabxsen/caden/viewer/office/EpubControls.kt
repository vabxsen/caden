package com.vabxsen.caden.viewer.office

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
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

/**
 * The book's table of contents, indented by level. The chapter being read is orange. Tapping one opens it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChaptersSheet(
    chapters: List<Chapter>,
    current: Int,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = CadenTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        contentColor = colors.textPrimary,
        dragHandle = { BottomSheetDefaults.DragHandle(color = colors.borderDashed) },
    ) {
        Text(
            text = stringResource(R.string.epub_chapters),
            style = CadenTheme.type.fileName,
            color = colors.textPrimary,
            modifier = Modifier
                .padding(horizontal = CadenDimens.ScreenHorizontal)
                .padding(bottom = CadenDimens.LabelGap),
        )
        val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        if (chapters.isEmpty()) {
            Text(
                text = stringResource(R.string.epub_no_chapters),
                style = CadenTheme.type.body,
                color = colors.textSecondary,
                modifier = Modifier
                    .padding(horizontal = CadenDimens.ScreenHorizontal)
                    .padding(bottom = CadenDimens.SheetBottomPadding + bottom),
            )
            return@ModalBottomSheet
        }
        // Open with the current chapter near the top.
        val listState = rememberLazyListState(initialFirstVisibleItemIndex = (current - 1).coerceAtLeast(0))
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = CadenDimens.SheetBottomPadding + bottom),
            modifier = Modifier.fillMaxWidth(),
        ) {
            itemsIndexed(chapters) { index, chapter ->
                val selected = index == current
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = CadenDimens.MinTouchTarget)
                        .clickable(role = Role.Button) { onPick(index) }
                        .semantics(mergeDescendants = true) { this.selected = selected }
                        .padding(
                            start = CadenDimens.ScreenHorizontal + CadenDimens.ChapterIndent * chapter.level,
                            end = CadenDimens.ScreenHorizontal,
                            top = CadenDimens.ControlsVerticalPadding,
                            bottom = CadenDimens.ControlsVerticalPadding,
                        ),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = chapter.label,
                        style = CadenTheme.type.body,
                        color = if (selected) colors.accent else colors.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
