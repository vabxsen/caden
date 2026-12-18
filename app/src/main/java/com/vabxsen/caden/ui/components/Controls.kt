package com.vabxsen.caden.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenShapes
import com.vabxsen.caden.ui.theme.CadenTheme

/** One option of [ChoicePills]. */
class Choice<T>(val value: T, val label: String)

/**
 * Two or three options side by side in a `surface` track; the selected one is a light pill
 * (`textPrimary` with dark text), like the active item of the floating nav.
 */
@Composable
fun <T> ChoicePills(
    choices: List<Choice<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CadenTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CadenShapes.Field)
            .background(colors.surface)
            .padding(CadenDimens.ChoiceInset)
            .selectableGroup(),
    ) {
        choices.forEach { choice ->
            val isSelected = choice.value == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = CadenDimens.MinTouchTarget - CadenDimens.ChoiceInset * 2)
                    .clip(CadenShapes.IconButton)
                    .background(if (isSelected) colors.textPrimary else colors.surface)
                    .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onSelect(choice.value) })
                    .padding(horizontal = CadenDimens.ChoiceInset * 2, vertical = CadenDimens.ChoiceInset * 2),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = choice.label,
                    style = CadenTheme.type.button,
                    color = if (isSelected) colors.background else colors.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** An on/off switch in Caden colours: orange track when on. */
@Composable
fun CadenSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier) {
    val colors = CadenTheme.colors
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        colors = SwitchDefaults.colors(
            checkedThumbColor = colors.onPdf,
            checkedTrackColor = colors.accent,
            checkedBorderColor = colors.accent,
            uncheckedThumbColor = colors.textSecondary,
            uncheckedTrackColor = colors.surface,
            uncheckedBorderColor = colors.borderDashed,
        ),
    )
}

/**
 * A small dialog on `surface`: a title, [content], then Cancel and a confirm button (orange text).
 * The confirm button is greyed out while [confirmEnabled] is false. [onDismissRequest] (Back, or a tap outside)
 * is the dismiss button's action unless given.
 */
@Composable
fun CadenDialog(
    title: String,
    confirmLabel: String,
    dismissLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmEnabled: Boolean = true,
    onDismissRequest: () -> Unit = onDismiss,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val colors = CadenTheme.colors
    Dialog(onDismissRequest = onDismissRequest) {
        Column(
            modifier = Modifier
                .widthIn(max = CadenDimens.DialogMaxWidth)
                .fillMaxWidth()
                .clip(CadenShapes.Dialog)
                .background(colors.surface)
                .padding(CadenDimens.DialogPadding)
                .semantics { paneTitle = title },
        ) {
            Text(text = title, style = CadenTheme.type.fileName, color = colors.textPrimary)
            Spacer(Modifier.height(CadenDimens.LabelGap * 2))
            content()
            Spacer(Modifier.height(CadenDimens.LabelGap * 2))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(CadenDimens.DialogButtonGap, Alignment.End),
            ) {
                DialogButton(text = dismissLabel, color = colors.textSecondary, enabled = true, onClick = onDismiss)
                DialogButton(
                    text = confirmLabel,
                    color = if (confirmEnabled) colors.accent else colors.textSecondary,
                    enabled = confirmEnabled,
                    onClick = onConfirm,
                )
            }
        }
    }
}

@Composable
internal fun DialogButton(text: String, color: Color, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .heightIn(min = CadenDimens.MinTouchTarget)
            .clip(CadenShapes.IconButton)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = CadenDimens.FieldHorizontalPadding),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, style = CadenTheme.type.button, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * A text field on `surface` with an orange outline while focused (the search field's look): one line, or with
 * [lines] above 1, that many lines tall (growing to twice that as text is added, then scrolling).
 * [secure] hides what is typed (passwords). [error] draws the outline orange even when not focused.
 */
@Composable
fun CadenTextField(
    state: TextFieldState,
    hint: String,
    modifier: Modifier = Modifier,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: KeyboardActionHandler? = null,
    secure: Boolean = false,
    error: Boolean = false,
    lines: Int = 1,
    inputTransformation: InputTransformation? = null,
) {
    val colors = CadenTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val textStyle = CadenTheme.type.body.copy(color = colors.textPrimary)
    val decorator = TextFieldDecorator { innerTextField ->
        Box(
            modifier = Modifier
                .heightIn(min = CadenDimens.SearchFieldHeight)
                .clip(CadenShapes.Field)
                .background(colors.background)
                .border(
                    width = CadenDimens.FieldBorderWidth,
                    color = if (focused || error) colors.accent else colors.border,
                    shape = CadenShapes.Field,
                )
                .padding(horizontal = CadenDimens.FieldHorizontalPadding)
                .then(if (lines > 1) Modifier.padding(vertical = CadenDimens.FieldVerticalPadding) else Modifier),
            contentAlignment = if (lines > 1) Alignment.TopStart else Alignment.CenterStart,
        ) {
            if (state.text.isEmpty()) {
                Text(text = hint, style = CadenTheme.type.body, color = colors.textSecondary, maxLines = 1)
            }
            innerTextField()
        }
    }
    if (secure) {
        BasicSecureTextField(
            state = state,
            modifier = modifier.fillMaxWidth(),
            textStyle = textStyle,
            cursorBrush = SolidColor(colors.accent),
            keyboardOptions = keyboardOptions,
            onKeyboardAction = onKeyboardAction,
            interactionSource = interactionSource,
            decorator = decorator,
        )
    } else {
        BasicTextField(
            state = state,
            modifier = modifier.fillMaxWidth(),
            lineLimits = if (lines > 1) {
                TextFieldLineLimits.MultiLine(minHeightInLines = lines, maxHeightInLines = lines * 2)
            } else {
                TextFieldLineLimits.SingleLine
            },
            inputTransformation = inputTransformation,
            textStyle = textStyle,
            cursorBrush = SolidColor(colors.accent),
            keyboardOptions = keyboardOptions,
            onKeyboardAction = onKeyboardAction,
            interactionSource = interactionSource,
            decorator = decorator,
        )
    }
}
