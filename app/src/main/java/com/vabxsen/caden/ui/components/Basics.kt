package com.vabxsen.caden.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.vabxsen.caden.R
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenShapes
import com.vabxsen.caden.ui.theme.CadenTheme

/** "caden" in Space Grotesk followed by an orange dot. */
@Composable
fun Wordmark(modifier: Modifier = Modifier) {
    val colors = CadenTheme.colors
    val appName = stringResource(R.string.app_name)
    Text(
        text = buildAnnotatedString {
            append("caden")
            withStyle(SpanStyle(color = colors.accent)) { append(".") }
        },
        style = CadenTheme.type.wordmark,
        color = colors.textPrimary,
        maxLines = 1,
        modifier = modifier.clearAndSetSemantics {
            contentDescription = appName
            heading()
        },
    )
}

/** 44 × 44 dp icon button on `surface` with a 14 dp radius. */
@Composable
fun CadenIconButton(
    @DrawableRes icon: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = CadenTheme.colors.textPrimary,
) {
    val colors = CadenTheme.colors
    Box(
        modifier = modifier
            .size(CadenDimens.IconButtonSize)
            .clip(CadenShapes.IconButton)
            .background(colors.surface)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = contentDescription,
            modifier = Modifier.size(CadenDimens.IconButtonIcon),
            tint = tint,
        )
    }
}

/** The one strong action in a bar ("Save copy"): filled with ink (orange), at least 44 dp tall. */
@Composable
fun CadenInkButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = CadenTheme.colors
    Box(
        modifier = modifier
            .heightIn(min = CadenDimens.MinTouchTarget)
            .clip(CadenShapes.IconButton)
            .background(colors.ink)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = CadenDimens.InkButtonPadding),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, style = CadenTheme.type.button, color = colors.onInk, maxLines = 1)
    }
}

/** Secondary text button on `surface`, at least 44 dp tall. */
@Composable
fun CadenButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
) {
    val colors = CadenTheme.colors
    Row(
        modifier = modifier
            .heightIn(min = CadenDimens.MinTouchTarget)
            .clip(CadenShapes.IconButton)
            .background(colors.surface)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (icon != null) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = colors.textPrimary,
            )
        }
        Text(text = text, style = CadenTheme.type.button, color = colors.textPrimary)
    }
}

/** Section label: 13 sp semibold, all caps, `textSecondary`. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        style = CadenTheme.type.sectionLabel,
        color = CadenTheme.colors.textSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.semantics { heading() },
    )
}

/** A heading inside a screen, such as "Opened lately": Space Grotesk, `textPrimary`. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = CadenTheme.type.sectionTitle,
        color = CadenTheme.colors.textPrimary,
        modifier = modifier.semantics { heading() },
    )
}

/** One-line empty state, so a list is never a blank screen. */
@Composable
fun EmptyLine(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = CadenTheme.type.body,
        color = CadenTheme.colors.textSecondary,
        modifier = modifier,
    )
}
