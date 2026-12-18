package com.vabxsen.caden.viewer.pdf

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.vabxsen.caden.R
import com.vabxsen.caden.data.markup.Signature
import com.vabxsen.caden.ui.components.DialogButton
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenShapes
import com.vabxsen.caden.ui.theme.CadenTheme

/**
 * Drawing a signature: a sheet of paper with a line to sign on. Save keeps it in Caden (and places it); Clear
 * starts again; Cancel leaves without saving. A tap outside does nothing, so a stray touch never loses the drawing.
 */
@Composable
internal fun SignaturePadDialog(onSave: (Signature) -> Unit, onDismiss: () -> Unit) {
    val colors = CadenTheme.colors
    val pen = with(LocalDensity.current) { CadenDimens.SignaturePen.toPx() }
    // Finished strokes, and the one being drawn (x, y pairs in the pad's pixels).
    val strokes = remember { mutableStateListOf<List<Float>>() }
    var current by remember { mutableStateOf<List<Float>>(emptyList()) }
    val title = stringResource(R.string.sign_draw_title)
    val padLabel = stringResource(R.string.sign_pad)

    Dialog(onDismissRequest = {}, properties = DialogProperties(dismissOnClickOutside = false)) {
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
            Spacer(Modifier.height(CadenDimens.LabelGap))
            Text(text = stringResource(R.string.sign_draw_body), style = CadenTheme.type.metadata, color = colors.textSecondary)
            Spacer(Modifier.height(CadenDimens.LabelGap * 2))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(CadenDimens.SignaturePadHeight)
                    .clip(CadenShapes.Field)
                    .background(colors.paper)
                    // Paper on a light dialog is white on white: the border shows where to sign.
                    .border(CadenDimens.FieldBorderWidth, colors.border, CadenShapes.Field)
                    .semantics { contentDescription = padLabel }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            down.consume()
                            val points = ArrayList<Float>()
                            points += down.position.x
                            points += down.position.y
                            current = points.toList()
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                val p = change.position
                                val lastX = points[points.size - 2]
                                val lastY = points[points.size - 1]
                                // Skip points closer than half a pen to the last one: they add nothing.
                                if ((Offset(p.x, p.y) - Offset(lastX, lastY)).getDistance() >= pen / 2f) {
                                    points += p.x.coerceIn(0f, size.width.toFloat())
                                    points += p.y.coerceIn(0f, size.height.toFloat())
                                    current = points.toList()
                                }
                                change.consume()
                            }
                            strokes += points.toList()
                            current = emptyList()
                        }
                    }
                    .drawBehind {
                        val line = CadenDimens.SignatureLine.toPx()
                        val baseline = size.height * BASELINE
                        val inset = CadenDimens.DialogPadding.toPx()
                        drawLine(colors.paperGrid, Offset(inset, baseline), Offset(size.width - inset, baseline), line)
                        val whole = Rect(0f, 0f, size.width, size.height)
                        val drawn = if (current.isEmpty()) strokes else strokes + listOf(current)
                        // Draw in pad pixels: a "signature" whose box is the whole pad.
                        val pad = Signature(
                            aspectRatio = size.width / size.height,
                            strokeWidth = pen / size.height,
                            strokes = drawn.map { stroke ->
                                List(stroke.size) { i -> if (i % 2 == 0) stroke[i] / size.width else stroke[i] / size.height }
                            },
                        )
                        drawSignature(pad, whole, colors.onPaper)
                    },
            )
            Spacer(Modifier.height(CadenDimens.LabelGap * 2))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(CadenDimens.DialogButtonGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val hasInk = strokes.isNotEmpty()
                DialogButton(
                    text = stringResource(R.string.sign_clear),
                    color = if (hasInk) colors.textPrimary else colors.textSecondary,
                    enabled = hasInk,
                    onClick = { strokes.clear() },
                )
                Spacer(Modifier.weight(1f))
                DialogButton(text = stringResource(R.string.action_cancel), color = colors.textSecondary, enabled = true, onClick = onDismiss)
                DialogButton(
                    text = stringResource(R.string.sign_save),
                    color = if (hasInk) colors.accent else colors.textSecondary,
                    enabled = hasInk,
                    onClick = { Signature.fromPoints(strokes.toList(), pen)?.let(onSave) },
                )
            }
        }
    }
}

/** The signing line sits this far down the pad. */
private const val BASELINE = 0.72f
