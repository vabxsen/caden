package com.vabxsen.caden.ui.make

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.min
import com.vabxsen.caden.R
import com.vabxsen.caden.data.make.Crop
import com.vabxsen.caden.data.make.DraftPage
import com.vabxsen.caden.ui.components.ScreenHeader
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenTheme
import com.vabxsen.caden.viewer.PanelButton
import com.vabxsen.caden.viewer.PanelTileSpec
import com.vabxsen.caden.viewer.PanelTiles
import com.vabxsen.caden.viewer.ViewerPanel
import com.vabxsen.caden.viewer.rememberShortWindow

/** One page of the new PDF, large, with its tools: Rotate, Crop, Move earlier, Move later and Remove. */
@Composable
internal fun EditPageScreen(
    page: DraftPage,
    number: Int,
    count: Int,
    previews: PagePreviews,
    onTurn: () -> Unit,
    onCrop: (Crop) -> Unit,
    onMove: (Int) -> Unit,
    onRemove: () -> Unit,
    onDone: () -> Unit,
    onPanelHeight: (Dp) -> Unit,
) {
    // The crop being drawn, as the page is turned on screen; null when not cropping.
    var crop by remember(page.file) { mutableStateOf<Crop?>(null) }
    BackHandler { if (crop != null) crop = null else onDone() }
    val short = rememberShortWindow()
    val description = stringResource(R.string.make_page_of, number, count)
    // The whole picture, for choosing what to keep, or the page as it will come out.
    val shown = if (crop != null) page.copy(crop = Crop.Whole) else page
    val picture = rememberPagePicture(shown, previews, EDITOR_PIXELS)

    Column(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .statusBarsPadding()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(horizontal = CadenDimens.ScreenHorizontal)
                .padding(top = if (short) CadenDimens.LabelGap else CadenDimens.ScreenTop),
        ) {
            ScreenHeader(
                title = if (crop != null) stringResource(R.string.make_crop) else description,
                onBack = { if (crop != null) crop = null else onDone() },
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = if (short) CadenDimens.LabelGap else CadenDimens.ScreenTop),
                contentAlignment = Alignment.Center,
            ) {
                val cropping = crop
                if (cropping == null) {
                    PageSheet(page, picture, Modifier.semantics { contentDescription = description })
                } else {
                    CropFrame(shown, picture, cropping, onChange = { crop = it })
                }
            }
        }
        ViewerPanel(
            onContentHeight = onPanelHeight,
            verticalPadding = if (short) CadenDimens.PanelCompactPadding else CadenDimens.PanelVerticalPadding,
        ) {
            val cropping = crop
            if (cropping != null) {
                if (!short) {
                    Text(
                        text = stringResource(R.string.make_crop_hint),
                        style = CadenTheme.type.body,
                        color = CadenTheme.colors.textSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(CadenDimens.PanelGap)) {
                    PanelButton(stringResource(R.string.action_cancel), { crop = null }, Modifier.weight(1f))
                    PanelButton(
                        text = stringResource(R.string.make_crop_done),
                        onClick = {
                            onCrop(cropping.turned(-page.turns))
                            crop = null
                        },
                        modifier = Modifier.weight(1f),
                        ink = true,
                    )
                }
                return@ViewerPanel
            }
            val tiles = listOf(
                PanelTileSpec(R.drawable.ic_rotate, stringResource(R.string.make_rotate), onTurn),
                PanelTileSpec(
                    icon = R.drawable.ic_crop,
                    label = stringResource(R.string.make_crop),
                    onClick = { crop = page.crop.turned(page.turns) },
                ),
                PanelTileSpec(
                    icon = R.drawable.ic_arrow_left,
                    label = stringResource(R.string.make_move_earlier),
                    onClick = { onMove(-1) },
                    enabled = number > 1,
                ),
                PanelTileSpec(
                    icon = R.drawable.ic_arrow_right,
                    label = stringResource(R.string.make_move_later),
                    onClick = { onMove(1) },
                    enabled = number < count,
                ),
                PanelTileSpec(R.drawable.ic_trash, stringResource(R.string.browse_remove_confirm), onRemove),
            )
            PanelTiles(tiles)
            if (!short) PanelButton(stringResource(R.string.update_done), onDone, Modifier.fillMaxWidth(), ink = true)
        }
    }
}

/** The whole picture with a frame around what to keep: drag a corner to change it, or the middle to move it. */
@Composable
private fun CropFrame(page: DraftPage, picture: ImageBitmap?, crop: Crop, onChange: (Crop) -> Unit) {
    val colors = CadenTheme.colors
    val currentCrop by rememberUpdatedState(crop)
    val currentOnChange by rememberUpdatedState(onChange)
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // Clear of the edges, so the corner handles are whole and easy to reach.
        val margin = CadenDimens.CropHandle
        val scale = min((maxWidth - margin) / page.size.width, (maxHeight - margin) / page.size.height)
        val width = scale * page.size.width
        val height = scale * page.size.height
        Box(Modifier.size(width, height)) {
            if (picture != null) {
                Image(picture, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            }
            Canvas(Modifier.fillMaxSize()) {
                val left = crop.left * size.width
                val top = crop.top * size.height
                val right = crop.right * size.width
                val bottom = crop.bottom * size.height
                val shade = colors.cropShade
                drawRect(shade, size = Size(size.width, top))
                drawRect(shade, topLeft = Offset(0f, bottom), size = Size(size.width, size.height - bottom))
                drawRect(shade, topLeft = Offset(0f, top), size = Size(left, bottom - top))
                drawRect(shade, topLeft = Offset(right, top), size = Size(size.width - right, bottom - top))
            }
            Box(
                Modifier
                    .offset(width * crop.left, height * crop.top)
                    .size(width * (crop.right - crop.left), height * (crop.bottom - crop.top))
                    .border(CadenDimens.CropLine, colors.accent)
                    .pointerInput(width, height) {
                        detectDragGestures { change, drag ->
                            change.consume()
                            currentOnChange(currentCrop.movedBy(drag.x / width.toPx(), drag.y / height.toPx()))
                        }
                    },
            )
            Crop.Corner.entries.forEach { corner ->
                val touch = CadenDimens.MinTouchTarget
                Box(
                    modifier = Modifier
                        .offset(
                            x = width * (if (corner.isLeft) crop.left else crop.right) - touch / 2,
                            y = height * (if (corner.isTop) crop.top else crop.bottom) - touch / 2,
                        )
                        .size(touch)
                        // Dragging a corner near the screen's edge must not count as the Back gesture.
                        .systemGestureExclusion()
                        .pointerInput(corner, width, height) {
                            detectDragGestures { change, drag ->
                                change.consume()
                                currentOnChange(
                                    currentCrop.withCorner(corner, drag.x / width.toPx(), drag.y / height.toPx()),
                                )
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .size(CadenDimens.CropHandle)
                            .background(colors.accent, CircleShape)
                            .border(CadenDimens.CropLine, colors.paper, CircleShape),
                    )
                }
            }
        }
    }
}

/** How large the editor reads its picture. */
private const val EDITOR_PIXELS = 1600
