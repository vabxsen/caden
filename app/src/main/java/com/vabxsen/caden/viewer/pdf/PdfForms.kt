package com.vabxsen.caden.viewer.pdf

import android.graphics.PointF
import android.graphics.RectF
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import com.vabxsen.caden.R
import com.vabxsen.caden.ui.components.CadenDialog
import com.vabxsen.caden.ui.components.CadenTextField
import com.vabxsen.caden.ui.library.SheetAction
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenShapes
import com.vabxsen.caden.ui.theme.CadenTheme

/** The kinds of PDF form field Caden tells apart. */
enum class PdfFieldType { TEXT, CHECKBOX, RADIO, COMBO, LIST, BUTTON, SIGNATURE, OTHER }

/** One choice in a drop-down or list field. */
@Immutable
data class PdfFieldOption(val label: String, val selected: Boolean)

/**
 * A form field (a widget) on a page: where it is (page points), what kind it is and what it holds. [index] is the
 * widget's number on its page, which edits refer to. [maxLength] is -1 for no limit.
 */
@Immutable
data class PdfFormField(
    val page: Int,
    val index: Int,
    val type: PdfFieldType,
    val bounds: RectF,
    val label: String?,
    val text: String?,
    val maxLength: Int,
    val multiline: Boolean,
    val editableText: Boolean,
    val multiSelect: Boolean,
    val readOnly: Boolean,
    val options: List<PdfFieldOption>,
) {
    /** Can be filled in from Caden: text, ticks, choices, and signature boxes (which take a drawn signature). */
    val fillable: Boolean get() = !readOnly && type in FILLABLE_TYPES

    /** The point to click for a tick box or option: its middle. */
    val centre: PointF get() = PointF(bounds.centerX(), bounds.centerY())

    private companion object {
        val FILLABLE_TYPES = setOf(
            PdfFieldType.TEXT,
            PdfFieldType.CHECKBOX,
            PdfFieldType.RADIO,
            PdfFieldType.COMBO,
            PdfFieldType.LIST,
            PdfFieldType.SIGNATURE,
        )
    }
}

/** A change to a form field on page [page], widget [index]. */
sealed interface PdfFormEdit {
    val page: Int
    val index: Int

    /** Ticks or unticks a box, or picks an option: a click at [point] (page points). */
    data class Click(override val page: Int, override val index: Int, val point: PointF) : PdfFormEdit

    data class SetText(override val page: Int, override val index: Int, val text: String) : PdfFormEdit

    /** Picks the options at [indices] in a drop-down or list. */
    data class Choose(override val page: Int, override val index: Int, val indices: List<Int>) : PdfFormEdit
}

/**
 * Filling in a text field: its current text in a field one line tall, or several for a field of several lines,
 * at most the field's own length. Done sets it; Cancel leaves it.
 */
@Composable
internal fun FormTextDialog(field: PdfFormField, onDone: (String) -> Unit, onDismiss: () -> Unit) {
    val state = rememberTextFieldState(initialText = field.text.orEmpty())
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val limit = remember(field.maxLength) {
        if (field.maxLength > 0) InputTransformation.maxLength(field.maxLength) else null
    }
    CadenDialog(
        title = field.label ?: stringResource(R.string.form_fill_in),
        confirmLabel = stringResource(R.string.form_done),
        dismissLabel = stringResource(R.string.action_cancel),
        onConfirm = { onDone(state.text.toString()) },
        onDismiss = onDismiss,
    ) {
        CadenTextField(
            state = state,
            hint = stringResource(R.string.form_type_here),
            modifier = Modifier.focusRequester(focus),
            lines = if (field.multiline) FORM_TEXT_LINES else 1,
            inputTransformation = limit,
            keyboardOptions = KeyboardOptions(imeAction = if (field.multiline) ImeAction.Default else ImeAction.Done),
            onKeyboardAction = if (field.multiline) null else { _ -> onDone(state.text.toString()) },
        )
    }
}

/** A text field of several lines opens this many lines tall. */
private const val FORM_TEXT_LINES = 4

/**
 * Picking from a drop-down or list field: its options, the chosen ones in orange with a tick. One choice closes
 * the sheet at once; a list that takes several has Done. A drop-down that also takes typed text offers that too.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FormChoiceSheet(
    field: PdfFormField,
    onChoose: (List<Int>) -> Unit,
    onTypeInstead: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val colors = CadenTheme.colors
    val chosen = remember(field) {
        mutableStateListOf<Int>().apply { field.options.forEachIndexed { index, option -> if (option.selected) add(index) } }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        contentColor = colors.textPrimary,
        dragHandle = { BottomSheetDefaults.DragHandle(color = colors.borderDashed) },
    ) {
        Text(
            text = field.label ?: stringResource(R.string.form_choose),
            style = CadenTheme.type.fileName,
            color = colors.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(horizontal = CadenDimens.ScreenHorizontal)
                .padding(bottom = CadenDimens.LabelGap),
        )
        val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f, fill = false)) {
            itemsIndexed(field.options) { index, option ->
                val isChosen = index in chosen
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = CadenDimens.MinTouchTarget)
                        .clickable(role = if (field.multiSelect) Role.Checkbox else Role.RadioButton) {
                            if (field.multiSelect) {
                                if (isChosen) chosen.remove(index) else chosen.add(index)
                            } else {
                                onChoose(listOf(index))
                            }
                        }
                        .semantics(mergeDescendants = true) { selected = isChosen }
                        .padding(horizontal = CadenDimens.ScreenHorizontal, vertical = CadenDimens.ControlsVerticalPadding),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = option.label.ifBlank { " " },
                        style = CadenTheme.type.body,
                        color = if (isChosen) colors.accent else colors.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(CadenDimens.LabelGap))
                    Box(
                        modifier = Modifier
                            .size(CadenDimens.IconButtonIcon)
                            .border(CadenDimens.FieldBorderWidth, if (isChosen) colors.accent else colors.borderDashed, CadenShapes.Field),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isChosen) {
                            Icon(
                                painter = painterResource(R.drawable.ic_check),
                                contentDescription = null,
                                tint = colors.accent,
                            )
                        }
                    }
                }
            }
        }
        if (onTypeInstead != null) {
            SheetAction(icon = R.drawable.ic_type, label = stringResource(R.string.form_type_instead), onClick = onTypeInstead)
        }
        if (field.multiSelect) {
            SheetAction(icon = R.drawable.ic_check, label = stringResource(R.string.form_done)) { onChoose(chosen.sorted()) }
        }
        Spacer(Modifier.height(CadenDimens.SheetBottomPadding + bottom))
    }
}
