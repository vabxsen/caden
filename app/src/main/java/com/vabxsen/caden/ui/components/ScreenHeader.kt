package com.vabxsen.caden.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.vabxsen.caden.R
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenTheme

/**
 * Screen title in Space Grotesk, with an optional back button and an optional coloured dot
 * after the title (used by type lists, like the wordmark's dot).
 */
@Composable
fun ScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    dotColor: Color? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colors = CadenTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = CadenDimens.IconButtonSize),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            CadenIconButton(
                icon = R.drawable.ic_arrow_left,
                contentDescription = stringResource(R.string.action_back),
                onClick = onBack,
            )
            Spacer(Modifier.width(14.dp))
        }
        Text(
            text = buildAnnotatedString {
                append(title)
                if (dotColor != null) {
                    withStyle(SpanStyle(color = dotColor)) { append(".") }
                }
            },
            style = CadenTheme.type.screenTitle,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .clearAndSetSemantics {
                    contentDescription = title
                    heading()
                },
        )
        actions()
    }
}
