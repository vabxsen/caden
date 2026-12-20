package com.vabxsen.caden.ui.components

import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import com.vabxsen.caden.R
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenMotion
import com.vabxsen.caden.ui.theme.CadenShapes
import com.vabxsen.caden.ui.theme.CadenTheme

/** Home's three tabs. */
enum class LibraryTab(@param:StringRes val label: Int) {
    RECENT(R.string.tab_recent),
    STARRED(R.string.tab_starred),
    FOLDERS(R.string.tab_folders),
}

/**
 * Recent / Starred / Folders: a `surface` track, 44 dp tall, with the chosen tab filled in ink (`textPrimary`).
 * Each tab's touch area is the track's full height.
 */
@Composable
fun LibraryTabs(selected: LibraryTab, onSelect: (LibraryTab) -> Unit, modifier: Modifier = Modifier) {
    val colors = CadenTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CadenShapes.Field)
            .background(colors.surface)
            .padding(horizontal = CadenDimens.TabInset / 2)
            .selectableGroup(),
    ) {
        LibraryTab.entries.forEach { tab ->
            val isSelected = tab == selected
            val container by animateColorAsState(
                targetValue = if (isSelected) colors.textPrimary else colors.surface,
                animationSpec = tween<Color>(CadenMotion.STANDARD_MS, easing = CadenMotion.StandardEasing),
                label = "tabContainer",
            )
            val content by animateColorAsState(
                targetValue = if (isSelected) colors.onInk else colors.textSecondary,
                animationSpec = tween<Color>(CadenMotion.STANDARD_MS, easing = CadenMotion.StandardEasing),
                label = "tabContent",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = CadenDimens.TabRowHeight)
                    .selectable(selected = isSelected, role = Role.Tab, onClick = { onSelect(tab) })
                    .padding(horizontal = CadenDimens.TabInset / 2, vertical = CadenDimens.TabInset),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = CadenDimens.TabRowHeight - CadenDimens.TabInset * 2)
                        .clip(CadenShapes.Tab)
                        .background(container)
                        .padding(horizontal = CadenDimens.TabInset * 2, vertical = CadenDimens.TabInset),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(tab.label),
                        style = CadenTheme.type.tabLabel,
                        color = content,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}
