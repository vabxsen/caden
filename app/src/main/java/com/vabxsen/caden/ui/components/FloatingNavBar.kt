package com.vabxsen.caden.ui.components

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import com.vabxsen.caden.R
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenMotion
import com.vabxsen.caden.ui.theme.CadenShapes
import com.vabxsen.caden.ui.theme.CadenTheme

/** The three tabs in the floating nav. */
enum class TopTab(@DrawableRes val icon: Int, @StringRes val label: Int) {
    HOME(R.drawable.ic_home, R.string.nav_home),
    BROWSE(R.drawable.ic_folder, R.string.nav_browse),
    STARRED(R.drawable.ic_star, R.string.nav_starred),
}

/**
 * Floating pill nav: 64 dp tall, 32 dp radius, `surface` with a 1 dp `border`.
 * The active tab is a 64 × 48 dp `textPrimary` pill with a dark icon.
 */
@Composable
fun FloatingNavBar(
    selected: TopTab,
    onSelect: (TopTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CadenTheme.colors
    Row(
        modifier = modifier
            .height(CadenDimens.NavHeight)
            .clip(CadenShapes.NavPill)
            .background(colors.surface)
            .border(CadenDimens.NavBorderWidth, colors.border, CadenShapes.NavPill)
            .padding(horizontal = CadenDimens.NavInnerPadding)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(CadenDimens.NavItemGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TopTab.entries.forEach { tab ->
            NavItem(tab = tab, selected = tab == selected, onClick = { onSelect(tab) })
        }
    }
}

@Composable
private fun NavItem(tab: TopTab, selected: Boolean, onClick: () -> Unit) {
    val colors = CadenTheme.colors
    val container by animateColorAsState(
        targetValue = if (selected) colors.textPrimary else colors.surface,
        animationSpec = tween<Color>(CadenMotion.STANDARD_MS, easing = CadenMotion.StandardEasing),
        label = "navItemContainer",
    )
    val content by animateColorAsState(
        targetValue = if (selected) colors.background else colors.textSecondary,
        animationSpec = tween<Color>(CadenMotion.STANDARD_MS, easing = CadenMotion.StandardEasing),
        label = "navItemContent",
    )
    Box(
        modifier = Modifier
            .size(width = CadenDimens.NavItemWidth, height = CadenDimens.NavItemHeight)
            .clip(CadenShapes.NavItem)
            .background(container)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(tab.icon),
            contentDescription = stringResource(tab.label),
            modifier = Modifier.size(CadenDimens.NavIcon),
            tint = content,
        )
    }
}
