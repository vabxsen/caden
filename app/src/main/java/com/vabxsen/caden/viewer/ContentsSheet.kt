package com.vabxsen.caden.viewer

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenTheme

/** One line of a table of contents. An entry that goes nowhere ([enabled] false) is shown but can't be tapped. */
@Immutable
data class ContentsEntry(val label: String, val level: Int, val enabled: Boolean = true)

/**
 * A table of contents in a bottom sheet: a PDF's outline, an EPUB's chapters or a Word document's headings,
 * indented by level. The entry being read ([current], or -1) is orange and the list opens near it. Tapping one
 * goes there.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ContentsSheet(
    title: String,
    entries: List<ContentsEntry>,
    current: Int,
    emptyText: String,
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
            text = title,
            style = CadenTheme.type.fileName,
            color = colors.textPrimary,
            modifier = Modifier
                .padding(horizontal = CadenDimens.ScreenHorizontal)
                .padding(bottom = CadenDimens.LabelGap),
        )
        val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        if (entries.isEmpty()) {
            Text(
                text = emptyText,
                style = CadenTheme.type.body,
                color = colors.textSecondary,
                modifier = Modifier
                    .padding(horizontal = CadenDimens.ScreenHorizontal)
                    .padding(bottom = CadenDimens.SheetBottomPadding + bottom),
            )
            return@ModalBottomSheet
        }
        // Open with the current entry near the top.
        val listState = rememberLazyListState(initialFirstVisibleItemIndex = (current - 1).coerceAtLeast(0))
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = CadenDimens.SheetBottomPadding + bottom),
            modifier = Modifier.fillMaxWidth(),
        ) {
            itemsIndexed(entries) { index, entry ->
                val selected = index == current
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = CadenDimens.MinTouchTarget)
                        .clickable(enabled = entry.enabled, role = Role.Button) { onPick(index) }
                        .semantics(mergeDescendants = true) { this.selected = selected }
                        .padding(
                            start = CadenDimens.ScreenHorizontal +
                                CadenDimens.ChapterIndent * entry.level.coerceIn(0, MAX_INDENT_LEVEL),
                            end = CadenDimens.ScreenHorizontal,
                            top = CadenDimens.ControlsVerticalPadding,
                            bottom = CadenDimens.ControlsVerticalPadding,
                        ),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = entry.label,
                        style = CadenTheme.type.body,
                        color = when {
                            selected -> colors.accent
                            entry.enabled -> colors.textPrimary
                            else -> colors.textSecondary
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Deeper entries are indented no further than this, so long outlines stay readable on a phone. */
private const val MAX_INDENT_LEVEL = 4
