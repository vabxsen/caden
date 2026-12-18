package com.vabxsen.caden.viewer.pdf

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.vabxsen.caden.R
import com.vabxsen.caden.data.db.MarkColor
import com.vabxsen.caden.data.db.PdfMark
import com.vabxsen.caden.data.markup.MarkRepository
import com.vabxsen.caden.ui.components.CadenDialog
import com.vabxsen.caden.ui.components.CadenTextField
import com.vabxsen.caden.ui.library.SheetAction
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenShapes
import com.vabxsen.caden.ui.theme.CadenTheme

/** The colour's name, for screen readers. */
@get:StringRes
internal val MarkColor.labelRes: Int
    get() = when (this) {
        MarkColor.YELLOW -> R.string.mark_color_yellow
        MarkColor.PDF -> R.string.mark_color_orange
        MarkColor.WORD -> R.string.mark_color_blue
        MarkColor.EXCEL -> R.string.mark_color_green
    }

/** One highlight colour to tap: a dot, ringed when [chosen]. Its touch area is [CadenDimens.MinTouchTarget]. */
@Composable
internal fun MarkSwatch(color: MarkColor, chosen: Boolean, onClick: () -> Unit) {
    val colors = CadenTheme.colors
    val label = stringResource(R.string.mark_highlight_in, stringResource(color.labelRes))
    Box(
        modifier = Modifier
            .size(CadenDimens.MinTouchTarget)
            .clip(CadenShapes.Pill)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = label
                selected = chosen
            }
            .drawBehind {
                val radius = CadenDimens.MarkSwatch.toPx() / 2f
                drawCircle(colors.highlight(color), radius)
                if (chosen) {
                    val ring = CadenDimens.MarkSwatchRing.toPx()
                    drawCircle(
                        colors.textPrimary,
                        radius + CadenDimens.MarkSwatchRingGap.toPx() + ring / 2f,
                        style = Stroke(width = ring),
                    )
                }
            },
    )
}

/** A highlight's text, set off by a bar in its colour. */
@Composable
private fun Quote(text: String, color: MarkColor, maxLines: Int, modifier: Modifier = Modifier) {
    val colors = CadenTheme.colors
    Row(modifier = modifier.height(IntrinsicSize.Min)) {
        Box(
            modifier = Modifier
                .width(CadenDimens.QuoteBarWidth)
                .fillMaxHeight()
                .clip(CadenShapes.Pill)
                .background(colors.highlight(color)),
        )
        Spacer(Modifier.width(CadenDimens.QuoteGap))
        Text(
            text = text.replace('\n', ' '),
            style = CadenTheme.type.body,
            color = colors.textSecondary,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * A tapped highlight: its text and note, its colour (tap another to change it), then Add or Edit note, Copy text
 * and Delete.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MarkSheet(
    mark: PdfMark,
    onColor: (MarkColor) -> Unit,
    onEditNote: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = CadenTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        contentColor = colors.textPrimary,
        dragHandle = { BottomSheetDefaults.DragHandle(color = colors.borderDashed) },
    ) {
        val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = CadenDimens.SheetBottomPadding + bottom)) {
            Column(
                modifier = Modifier.padding(horizontal = CadenDimens.ScreenHorizontal),
                verticalArrangement = Arrangement.spacedBy(CadenDimens.LabelGap),
            ) {
                Text(
                    text = stringResource(R.string.mark_page, mark.page + 1),
                    style = CadenTheme.type.metadata,
                    color = colors.textSecondary,
                )
                Quote(mark.text, mark.color, maxLines = QUOTE_LINES)
                mark.note?.let { note ->
                    Text(
                        text = note,
                        style = CadenTheme.type.body,
                        color = colors.textPrimary,
                        maxLines = NOTE_LINES,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MarkColor.entries.forEach { color ->
                        MarkSwatch(color = color, chosen = color == mark.color, onClick = { onColor(color) })
                    }
                }
            }
            SheetAction(
                icon = R.drawable.ic_sticky_note,
                label = stringResource(if (mark.note == null) R.string.mark_add_note else R.string.mark_edit_note),
                onClick = onEditNote,
            )
            SheetAction(icon = R.drawable.ic_copy, label = stringResource(R.string.mark_copy_text), onClick = onCopy)
            SheetAction(icon = R.drawable.ic_trash, label = stringResource(R.string.mark_delete), onClick = onDelete)
        }
    }
}

/** A highlight's text shows at most this many lines in its sheet, and its note this many. */
private const val QUOTE_LINES = 4
private const val NOTE_LINES = 8

/**
 * Writing a note: a field a few lines tall holding [initial]. For a new note ([initial] empty) Save waits for some
 * text; emptying an existing note and saving removes it.
 */
@Composable
internal fun NoteDialog(initial: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    val state = rememberTextFieldState(initialText = initial)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val limit = remember { InputTransformation.maxLength(MarkRepository.MAX_NOTE) }
    CadenDialog(
        title = stringResource(R.string.mark_note),
        confirmLabel = stringResource(R.string.mark_save),
        dismissLabel = stringResource(R.string.action_cancel),
        onConfirm = { onSave(state.text.toString()) },
        onDismiss = onDismiss,
        confirmEnabled = initial.isNotEmpty() || state.text.isNotBlank(),
    ) {
        CadenTextField(
            state = state,
            hint = stringResource(R.string.mark_note_hint),
            modifier = Modifier.focusRequester(focus),
            lines = NOTE_FIELD_LINES,
            inputTransformation = limit,
        )
    }
}

/** The note field opens this many lines tall. */
private const val NOTE_FIELD_LINES = 4

/** Every highlight and note in the file, in page order; tapping one goes to it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MarksListSheet(marks: List<PdfMark>, onPick: (PdfMark) -> Unit, onDismiss: () -> Unit) {
    val colors = CadenTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        contentColor = colors.textPrimary,
        dragHandle = { BottomSheetDefaults.DragHandle(color = colors.borderDashed) },
    ) {
        Text(
            text = stringResource(R.string.mark_list_title),
            style = CadenTheme.type.fileName,
            color = colors.textPrimary,
            modifier = Modifier
                .padding(horizontal = CadenDimens.ScreenHorizontal)
                .padding(bottom = CadenDimens.LabelGap),
        )
        val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        LazyColumn(
            contentPadding = PaddingValues(bottom = CadenDimens.SheetBottomPadding + bottom),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(marks, key = { it.id }) { mark ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = CadenDimens.MinTouchTarget)
                        .clickable(role = Role.Button) { onPick(mark) }
                        .semantics(mergeDescendants = true) {}
                        .padding(horizontal = CadenDimens.ScreenHorizontal, vertical = CadenDimens.ControlsVerticalPadding),
                    verticalArrangement = Arrangement.spacedBy(CadenDimens.ThumbnailLabelGap),
                ) {
                    Text(
                        text = stringResource(R.string.mark_page, mark.page + 1),
                        style = CadenTheme.type.metadata,
                        color = colors.textSecondary,
                    )
                    Quote(mark.text, mark.color, maxLines = LIST_QUOTE_LINES)
                    mark.note?.let { note ->
                        Text(
                            text = note,
                            style = CadenTheme.type.body,
                            color = colors.textPrimary,
                            maxLines = LIST_NOTE_LINES,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

private const val LIST_QUOTE_LINES = 2
private const val LIST_NOTE_LINES = 2
