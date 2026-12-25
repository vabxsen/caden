package com.vabxsen.caden.viewer.pdf

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.vabxsen.caden.R
import com.vabxsen.caden.data.db.MarkColor
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenShapes
import com.vabxsen.caden.ui.theme.CadenTheme
import com.vabxsen.caden.viewer.PanelButton
import com.vabxsen.caden.viewer.PanelTileSpec
import com.vabxsen.caden.viewer.PanelTiles
import com.vabxsen.caden.viewer.TileRole
import com.vabxsen.caden.viewer.ViewerPanel
import com.vabxsen.caden.viewer.rememberShortWindow

/** The Mark up panel's tools that stay chosen. Sign is an action: it places a signature and is done. */
enum class MarkupTool {
    /** Select text, then one tap highlights it in the panel's colour. */
    HIGHLIGHT,

    /** Select text, then one tap writes a note on it. */
    NOTE,

    /** The form fields stand out more; a tap fills one in (fields take taps with any tool). */
    FILL,
}

/**
 * The Mark up panel, docked under the pages in place of the controls, so the pages above still scroll and take
 * selections: the tools this PDF can use (Highlight and Note need text to select, Sign needs a device that can
 * write signatures, Fill form needs a form), a line on what to do next, the colour for new highlights and notes,
 * then Undo and Done. Signing hides it while the signature is placed.
 *
 * In a short window (a phone on its side) it is compact instead, one row or two, or it would cover the page: the
 * title, the page number and the hint beside the colours are left out.
 */
@Composable
internal fun MarkupPanel(
    controller: PdfMarkupController,
    state: PdfMarkupState,
    ui: PdfMarkupUiState,
    currentPage: Int,
    pageCount: Int,
    modifier: Modifier = Modifier,
    onContentHeight: ((Dp) -> Unit)? = null,
) {
    val colors = CadenTheme.colors
    // Highlights and notes need text to select: not a scan or a drawing.
    val canMark = controller.canMark && state.hasText != false
    LaunchedEffect(canMark) {
        if (!canMark && (ui.tool == MarkupTool.HIGHLIGHT || ui.tool == MarkupTool.NOTE)) {
            ui.tool = if (controller.canFillForms) MarkupTool.FILL else null
        }
    }
    val tool = ui.tool
    val tiles = listOfNotNull(
        PanelTileSpec(
            icon = R.drawable.ic_highlighter,
            label = stringResource(R.string.markup_highlight),
            onClick = { ui.tool = MarkupTool.HIGHLIGHT },
            on = tool == MarkupTool.HIGHLIGHT,
            role = TileRole.CHOICE,
        ).takeIf { canMark },
        PanelTileSpec(
            icon = R.drawable.ic_sticky_note,
            label = stringResource(R.string.mark_note),
            onClick = { ui.tool = MarkupTool.NOTE },
            on = tool == MarkupTool.NOTE,
            role = TileRole.CHOICE,
        ).takeIf { canMark },
        PanelTileSpec(
            icon = R.drawable.ic_pen_line,
            label = stringResource(R.string.sign_menu),
            onClick = { ui.sign(controller, state.savedSignature, currentPage) },
        ).takeIf { controller.canWriteMarkup },
        PanelTileSpec(
            icon = R.drawable.ic_square_check,
            label = stringResource(R.string.markup_fill),
            onClick = { ui.tool = MarkupTool.FILL },
            on = tool == MarkupTool.FILL,
            role = TileRole.CHOICE,
        ).takeIf { controller.canFillForms },
    )
    val hint = when (tool) {
        MarkupTool.HIGHLIGHT -> R.string.markup_hint_highlight
        MarkupTool.NOTE -> R.string.markup_hint_note
        MarkupTool.FILL -> R.string.markup_hint_fill
        // No tool chosen: Sign is the only one, or (a scan on a device that can't sign) none is.
        null -> R.string.markup_hint_sign.takeIf { controller.canWriteMarkup }
    }
    if (rememberShortWindow()) {
        val title = stringResource(R.string.markup_title)
        ViewerPanel(
            modifier = modifier.semantics { paneTitle = title },
            onContentHeight = onContentHeight,
            verticalPadding = CadenDimens.PanelCompactPadding,
        ) {
            CompactMarkup(
                tiles = tiles,
                // In place of the colours, for a tool that has none or a PDF without text to mark.
                hint = when {
                    tool == MarkupTool.FILL -> stringResource(R.string.markup_hint_fill)
                    !canMark -> stringResource(R.string.markup_no_text)
                    else -> null
                },
                ui = ui,
                canUndo = state.canUndo,
                onUndo = controller::undo,
            )
        }
        return
    }
    ViewerPanel(modifier = modifier, onContentHeight = onContentHeight) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.markup_title),
                style = CadenTheme.type.sectionTitle,
                color = colors.textPrimary,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
            Text(
                text = stringResource(R.string.viewer_page_description, currentPage + 1, pageCount),
                style = CadenTheme.type.metadata,
                color = colors.textSecondary,
                maxLines = 1,
            )
        }
        PanelTiles(tiles)
        if (hint != null) {
            Text(text = stringResource(hint), style = CadenTheme.type.metadata, color = colors.textSecondary)
        }
        if (!canMark) {
            Text(text = stringResource(R.string.markup_no_text), style = CadenTheme.type.metadata, color = colors.textSecondary)
        } else {
            ColourRow(chosen = ui.color, onChoose = { ui.color = it })
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(CadenDimens.PanelTileGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            UndoButton(enabled = state.canUndo, onClick = controller::undo)
            PanelButton(
                text = stringResource(R.string.markup_done),
                onClick = { ui.panelOpen = false },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/**
 * The compact panel: the tools, then the colours (or [hint] in their place), Undo and Done, all in one row where
 * there is room, else the tools on a row of their own.
 */
@Composable
private fun CompactMarkup(
    tiles: List<PanelTileSpec>,
    hint: String?,
    ui: PdfMarkupUiState,
    canUndo: Boolean,
    onUndo: () -> Unit,
) {
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val choice: @Composable RowScope.(Modifier) -> Unit = { room ->
        if (hint == null) {
            ColourSwatches(chosen = ui.color, onChoose = { ui.color = it })
        } else {
            Text(
                text = hint,
                style = CadenTheme.type.metadata,
                color = CadenTheme.colors.textSecondary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = room,
            )
        }
    }
    val done: @Composable () -> Unit = {
        UndoButton(enabled = canUndo, onClick = onUndo)
        PanelButton(
            text = stringResource(R.string.markup_done),
            onClick = { ui.panelOpen = false },
            modifier = Modifier.widthIn(min = CadenDimens.PanelCompactDoneWidth),
        )
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val swatches = CadenDimens.MinTouchTarget * MarkColor.entries.size + CadenDimens.PanelSwatchGap * (MarkColor.entries.size - 1)
        val others = swatches + CadenDimens.PanelButtonHeight + CadenDimens.PanelCompactDoneWidth * fontScale + CadenDimens.PanelGap * 3
        val tools = (CadenDimens.PanelCompactTileWidth * fontScale + CadenDimens.PanelTileGap) * tiles.size
        if (maxWidth >= tools + others) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(CadenDimens.PanelGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PanelTiles(tiles, Modifier.weight(1f))
                choice(Modifier.width(swatches))
                done()
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(CadenDimens.PanelCompactPadding)) {
                PanelTiles(tiles)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(CadenDimens.PanelTileGap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    choice(Modifier.weight(1f))
                    if (hint == null) Spacer(Modifier.weight(1f))
                    done()
                }
            }
        }
    }
}

/** "Colour", then the four highlight colours as a choice of one. */
@Composable
private fun ColourRow(chosen: MarkColor, onChoose: (MarkColor) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(R.string.markup_colour),
            style = CadenTheme.type.metadata,
            color = CadenTheme.colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Spacer(Modifier.width(CadenDimens.LabelGap))
        ColourSwatches(chosen, onChoose)
    }
}

@Composable
private fun ColourSwatches(chosen: MarkColor, onChoose: (MarkColor) -> Unit) {
    Row(
        modifier = Modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(CadenDimens.PanelSwatchGap),
    ) {
        MarkColor.entries.forEach { color ->
            PanelSwatch(color = color, chosen = color == chosen, onClick = { onChoose(color) })
        }
    }
}

/** One colour: a dot in a [CadenDimens.MinTouchTarget] circle, ringed in ink when chosen. */
@Composable
private fun PanelSwatch(color: MarkColor, chosen: Boolean, onClick: () -> Unit) {
    val colors = CadenTheme.colors
    val label = stringResource(R.string.mark_highlight_in, stringResource(color.labelRes))
    Box(
        modifier = Modifier
            .size(CadenDimens.MinTouchTarget)
            .clip(CadenShapes.Pill)
            .selectable(selected = chosen, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label }
            .drawBehind {
                val ring = CadenDimens.MarkSwatchRing.toPx()
                drawCircle(colors.highlight(color), CadenDimens.PanelSwatch.toPx() / 2f)
                if (chosen) drawCircle(colors.textPrimary, size.minDimension / 2f - ring / 2f, style = Stroke(width = ring))
            },
    )
}

/** Undo: an icon button on `background`, dimmed while there's nothing to take back. */
@Composable
private fun UndoButton(enabled: Boolean, onClick: () -> Unit) {
    val colors = CadenTheme.colors
    Box(
        modifier = Modifier
            .size(CadenDimens.PanelButtonHeight)
            .clip(CadenShapes.IconButton)
            .background(colors.background)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_undo),
            contentDescription = stringResource(R.string.markup_undo),
            modifier = Modifier.size(CadenDimens.IconButtonIcon),
            tint = if (enabled) colors.textPrimary else colors.borderDashed,
        )
    }
}
