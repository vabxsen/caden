package com.vabxsen.caden.viewer.pdf

import android.graphics.RectF
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import com.vabxsen.caden.R
import com.vabxsen.caden.data.db.MarkBoxes
import com.vabxsen.caden.data.db.MarkColor
import com.vabxsen.caden.data.db.PdfMark
import com.vabxsen.caden.data.markup.Signature
import com.vabxsen.caden.ui.components.CadenDialog
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenTheme
import com.vabxsen.caden.viewer.PanelButton
import com.vabxsen.caden.viewer.ViewerPanel

/** A note being written: on a new highlight over [selection] (in [color]), or on highlight [markId]. */
internal sealed interface NoteTarget {
    data class New(val selection: PdfTextSelection, val color: MarkColor = MarkColor.YELLOW) : NoteTarget

    data class Existing(val markId: Long, val initial: String) : NoteTarget
}

/** Where a signature goes once drawn: page [page], fitted to [field] if it is for a signature box. */
internal data class SignTarget(val page: Int, val field: RectF?)

/** Which mark-up sheet, dialog or panel is open over the pages. */
@Stable
internal class PdfMarkupUiState {
    /** The Mark up panel is docked under the pages, with [tool] chosen and [color] for new highlights and notes. */
    var panelOpen by mutableStateOf(false)
    var tool by mutableStateOf<MarkupTool?>(null)
    var color by mutableStateOf(MarkColor.YELLOW)

    /** The highlight whose sheet is open. */
    var markSheet by mutableStateOf<Long?>(null)
    var note by mutableStateOf<NoteTarget?>(null)

    /** The form field being filled in; [typeInstead] for a drop-down's own text. */
    var field by mutableStateOf<PdfFormField?>(null)
    var typeInstead by mutableStateOf(false)
    var showList by mutableStateOf(false)

    /** The signature pad is open, to place the signature at this target after. */
    var drawFor by mutableStateOf<SignTarget?>(null)

    /** Leaving with form entries or signatures not yet saved. */
    var confirmLeave by mutableStateOf(false)

    /** The viewer closes once the copy saved from the leave dialog is written. */
    var leaveAfterSave by mutableStateOf(false)

    /** Opens the Mark up panel over page [page], first time with the first tool this PDF can use. */
    fun openPanel(controller: PdfMarkupController, page: Int) {
        controller.checkText(page)
        if (tool == null) {
            tool = when {
                controller.canMark -> MarkupTool.HIGHLIGHT
                controller.canFillForms -> MarkupTool.FILL
                else -> null
            }
        }
        panelOpen = true
    }

    /** Sign on [page] (or in signature box [field]): with the saved signature, else draw one first. */
    fun sign(controller: PdfMarkupController, saved: Signature?, page: Int, field: RectF? = null) {
        if (saved != null) controller.startPlacing(page, field) else drawFor = SignTarget(page, field)
    }
}

/** What a tap on the pages does with highlights, form fields and signatures. */
@Composable
internal fun rememberPdfMarkupHooks(controller: PdfMarkupController, ui: PdfMarkupUiState): PdfMarkupHooks =
    remember(controller, ui) {
        PdfMarkupHooks(
            canMark = controller.canMark,
            canSign = controller.canWriteMarkup,
            onHighlight = { selection, color -> controller.highlight(selection, color) },
            onNote = { selection -> ui.note = NoteTarget.New(selection, ui.color) },
            onMark = { id -> ui.markSheet = id },
            onSignature = controller::startMoving,
            tool = { ui.tool.takeIf { ui.panelOpen } },
            color = { ui.color },
            onField = { field ->
                when (field.type) {
                    PdfFieldType.CHECKBOX, PdfFieldType.RADIO ->
                        controller.editForm(PdfFormEdit.Click(field.page, field.index, field.centre))
                    PdfFieldType.SIGNATURE ->
                        ui.sign(controller, controller.state.value.savedSignature, field.page, field.bounds)
                    PdfFieldType.TEXT, PdfFieldType.COMBO, PdfFieldType.LIST -> {
                        ui.typeInstead = false
                        ui.field = field
                    }
                    PdfFieldType.BUTTON, PdfFieldType.OTHER -> Unit
                }
            },
        )
    }

/**
 * The panel under the pages while a signature is being placed: how to move it, then Cancel (or Remove, for one
 * already placed) and Place. [onContentHeight] gets its height above the navigation bar.
 */
@Composable
internal fun SignaturePlacementBar(
    placing: SignaturePlacementState,
    controller: PdfMarkupController,
    modifier: Modifier = Modifier,
    onContentHeight: ((Dp) -> Unit)? = null,
) {
    ViewerPanel(modifier = modifier, onContentHeight = onContentHeight) {
        Text(
            text = stringResource(R.string.sign_place_hint),
            style = CadenTheme.type.metadata,
            color = CadenTheme.colors.textSecondary,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(CadenDimens.PanelTileGap),
        ) {
            if (placing.existingId != null) {
                PanelButton(
                    text = stringResource(R.string.sign_remove),
                    onClick = controller::removePlacing,
                    icon = R.drawable.ic_trash,
                    modifier = Modifier.weight(1f),
                )
            } else {
                PanelButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = controller::cancelPlacing,
                    icon = R.drawable.ic_x,
                    modifier = Modifier.weight(1f),
                )
            }
            PanelButton(
                text = stringResource(R.string.sign_place),
                onClick = controller::place,
                icon = R.drawable.ic_check,
                ink = true,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/**
 * The mark-up sheets and dialogs over the pages: a highlight's sheet, notes, the list of highlights, filling in a
 * field, the signature pad, and saving before leaving. [onCopy] copies a highlight's text; [onGoTo] goes to a
 * highlight from the list; [onSaveCopy] starts "Save a copy"; [onLeave] closes the viewer.
 */
@Composable
internal fun PdfMarkupDialogs(
    controller: PdfMarkupController,
    state: PdfMarkupState,
    ui: PdfMarkupUiState,
    onCopy: (String) -> Unit,
    onGoTo: (page: Int, y: Float?) -> Unit,
    onSaveCopy: () -> Unit,
    onLeave: () -> Unit,
) {
    ui.markSheet?.let { id ->
        val mark = state.marks.firstOrNull { it.id == id }
        if (mark == null) {
            // Deleted.
            ui.markSheet = null
        } else {
            MarkSheet(
                mark = mark,
                onColor = { color -> controller.setColor(mark.id, color) },
                onEditNote = {
                    ui.markSheet = null
                    ui.note = NoteTarget.Existing(mark.id, mark.note.orEmpty())
                },
                onCopy = {
                    ui.markSheet = null
                    onCopy(mark.text)
                },
                onDelete = {
                    ui.markSheet = null
                    controller.delete(mark.id)
                },
                onDismiss = { ui.markSheet = null },
            )
        }
    }
    ui.note?.let { target ->
        NoteDialog(
            initial = (target as? NoteTarget.Existing)?.initial.orEmpty(),
            onSave = { text ->
                ui.note = null
                when (target) {
                    is NoteTarget.New -> controller.highlight(
                        target.selection,
                        target.color,
                        note = text.trim().takeIf { it.isNotEmpty() },
                    )
                    is NoteTarget.Existing -> controller.setNote(target.markId, text)
                }
            },
            onDismiss = { ui.note = null },
        )
    }
    if (ui.showList) {
        MarksListSheet(
            marks = remember(state.marks) { state.marks.sortedWith(compareBy({ it.page }, { it.top })) },
            onPick = { mark ->
                ui.showList = false
                onGoTo(mark.page, mark.top)
            },
            onDismiss = { ui.showList = false },
        )
    }
    ui.field?.let { field ->
        val closeField = {
            ui.field = null
            ui.typeInstead = false
        }
        if (field.type == PdfFieldType.TEXT || ui.typeInstead) {
            FormTextDialog(
                field = field,
                onDone = { text ->
                    closeField()
                    controller.editForm(PdfFormEdit.SetText(field.page, field.index, text))
                },
                onDismiss = closeField,
            )
        } else {
            FormChoiceSheet(
                field = field,
                onChoose = { indices ->
                    closeField()
                    controller.editForm(PdfFormEdit.Choose(field.page, field.index, indices))
                },
                onTypeInstead = if (field.type == PdfFieldType.COMBO && field.editableText) {
                    { ui.typeInstead = true }
                } else {
                    null
                },
                onDismiss = closeField,
            )
        }
    }
    ui.drawFor?.let { target ->
        SignaturePadDialog(
            onSave = { signature ->
                ui.drawFor = null
                controller.saveSignature(signature)
                controller.startPlacing(target.page, target.field)
            },
            onDismiss = { ui.drawFor = null },
        )
    }
    if (ui.confirmLeave) {
        CadenDialog(
            title = stringResource(R.string.leave_title),
            confirmLabel = stringResource(R.string.leave_save),
            dismissLabel = stringResource(R.string.leave_discard),
            onConfirm = {
                ui.confirmLeave = false
                ui.leaveAfterSave = true
                onSaveCopy()
            },
            onDismiss = {
                ui.confirmLeave = false
                onLeave()
            },
            // A tap outside keeps the file open, changes and all.
            onDismissRequest = { ui.confirmLeave = false },
        ) {
            Text(text = stringResource(R.string.leave_body), style = CadenTheme.type.body, color = CadenTheme.colors.textSecondary)
        }
    }
}

/** Where a highlight starts on its page (points from the top), for going to it. */
private val PdfMark.top: Float? get() = MarkBoxes.decode(boxes).minOfOrNull { it.top }
