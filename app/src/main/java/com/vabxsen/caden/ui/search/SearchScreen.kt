package com.vabxsen.caden.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.vabxsen.caden.R
import com.vabxsen.caden.ui.components.CadenIconButton
import com.vabxsen.caden.ui.components.CadenScreen
import com.vabxsen.caden.ui.components.EmptyLine
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenShapes
import com.vabxsen.caden.ui.theme.CadenTheme

/** Phase 1: the field is focused on open. Searching (debounced, grouped by type) is Phase 5. */
@Composable
fun SearchScreen(onBack: () -> Unit) {
    val query = rememberTextFieldState()
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    CadenScreen(clearNav = false) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CadenIconButton(
                icon = R.drawable.ic_arrow_left,
                contentDescription = stringResource(R.string.action_back),
                onClick = onBack,
            )
            Spacer(Modifier.width(12.dp))
            SearchField(
                state = query,
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester),
            )
        }
        Spacer(Modifier.height(CadenDimens.SectionGap))
        EmptyLine(stringResource(R.string.search_coming))
    }
}

@Composable
private fun SearchField(
    state: TextFieldState,
    modifier: Modifier = Modifier,
) {
    val colors = CadenTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val hint = stringResource(R.string.search_hint)
    BasicTextField(
        state = state,
        modifier = modifier,
        lineLimits = TextFieldLineLimits.SingleLine,
        textStyle = CadenTheme.type.body.copy(color = colors.textPrimary),
        cursorBrush = SolidColor(colors.accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        interactionSource = interactionSource,
        decorator = TextFieldDecorator { innerTextField ->
            Row(
                modifier = Modifier
                    .heightIn(min = CadenDimens.SearchFieldHeight)
                    .clip(CadenShapes.Field)
                    .background(colors.surface)
                    .border(
                        width = 1.dp,
                        color = if (focused) colors.accent else colors.surface,
                        shape = CadenShapes.Field,
                    )
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_search),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = colors.textSecondary,
                )
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f)) {
                    if (state.text.isEmpty()) {
                        Text(
                            text = hint,
                            style = CadenTheme.type.body,
                            color = colors.textSecondary,
                            maxLines = 1,
                        )
                    }
                    innerTextField()
                }
            }
        },
    )
}
