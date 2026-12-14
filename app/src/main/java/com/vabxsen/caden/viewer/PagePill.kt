package com.vabxsen.caden.viewer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import com.vabxsen.caden.R
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenMotion
import com.vabxsen.caden.ui.theme.CadenShapes
import com.vabxsen.caden.ui.theme.CadenTheme

/**
 * "34 / 82" at the top right of the PDF and Word viewers. The viewer decides when it shows: while
 * scrolling, fading out [CadenMotion.PAGE_PILL_HIDE_MS] after scrolling stops.
 *
 * @param currentPage 0-based.
 * @param top where the pill's row starts: under the top bar, or near the top when the bar is hidden.
 */
@Composable
internal fun PagePill(
    currentPage: Int,
    pageCount: Int,
    visible: Boolean,
    top: Dp,
    modifier: Modifier = Modifier,
) {
    val colors = CadenTheme.colors
    val animatedTop by animateDpAsState(
        targetValue = top + CadenDimens.PagePillMargin,
        animationSpec = tween(CadenMotion.STANDARD_MS, easing = CadenMotion.StandardEasing),
        label = "pillTop",
    )
    val label = stringResource(R.string.viewer_page_pill, currentPage + 1, pageCount)
    val description = stringResource(R.string.viewer_page_description, currentPage + 1, pageCount)
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(CadenMotion.FAST_MS, easing = CadenMotion.StandardEasing)),
        exit = fadeOut(tween(CadenMotion.SLOW_MS, easing = CadenMotion.StandardEasing)),
        modifier = modifier.padding(top = animatedTop),
    ) {
        Text(
            text = label,
            style = CadenTheme.type.pageNumber,
            color = colors.textPrimary,
            maxLines = 1,
            modifier = Modifier
                .background(colors.surface, CadenShapes.Pill)
                .padding(
                    horizontal = CadenDimens.PagePillHorizontalPadding,
                    vertical = CadenDimens.PagePillVerticalPadding,
                )
                .clearAndSetSemantics { contentDescription = description },
        )
    }
}
