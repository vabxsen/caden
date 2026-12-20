package com.vabxsen.caden.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.vabxsen.caden.R
import com.vabxsen.caden.data.files.FileKind
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenMotion
import com.vabxsen.caden.ui.theme.CadenShapes
import com.vabxsen.caden.ui.theme.CadenTheme

/**
 * A file in the grid: a preview on paper with a type badge and, for a file read partway, a progress bar along its
 * foot; then the name and a detail line. Tap opens, long-press asks for the actions sheet. [progress] is 0..1.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FilePreviewCard(
    name: String,
    detail: String,
    kind: FileKind,
    progress: Float?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    preview: ImageBitmap? = null,
) {
    val colors = CadenTheme.colors
    // A preview already in memory shows at once; one that arrives later fades in over the drawn card.
    val shown by animateFloatAsState(
        targetValue = if (preview != null) 1f else 0f,
        animationSpec = tween(CadenMotion.STANDARD_MS, easing = CadenMotion.StandardEasing),
        label = "preview",
    )
    Column(
        modifier = modifier.combinedClickable(
            role = Role.Button,
            onLongClickLabel = stringResource(R.string.file_actions),
            onLongClick = onLongClick,
            onClick = onClick,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(CadenDimens.PreviewHeight)
                .shadow(CadenDimens.CardElevation, CadenShapes.Preview)
                .clip(CadenShapes.Preview)
                .background(colors.previewPaper),
        ) {
            val drawnCover = kind == FileKind.EPUB && preview == null
            val drawnAlpha = Modifier.graphicsLayer { alpha = 1f - shown }
            if (kind == FileKind.EPUB) {
                Box(Modifier.fillMaxSize().then(drawnAlpha).background(kind.tileColor()))
            }
            if (preview != null) {
                Image(
                    bitmap = preview,
                    // Decorative: the name below says what the file is.
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize().graphicsLayer { alpha = shown },
                )
            }
            // The drawing starts under the badge, so large text never covers it.
            Column(Modifier.fillMaxSize()) {
                FileTypeBadge(
                    kind = kind,
                    swapped = drawnCover,
                    modifier = Modifier.padding(
                        start = CadenDimens.BadgeInset,
                        top = CadenDimens.BadgeInset,
                        bottom = CadenDimens.PreviewBadgeGap,
                    ),
                )
                DrawnPreview(kind = kind, name = name, modifier = Modifier.weight(1f).then(drawnAlpha))
            }
            if (progress != null) {
                ProgressFoot(progress = progress, color = if (drawnCover) kind.onTileColor() else kind.tileColor())
            }
        }
        Spacer(Modifier.height(CadenDimens.PreviewToName))
        Text(
            text = name,
            style = CadenTheme.type.fileName,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(CadenDimens.NameToDetail))
        Text(
            text = detail,
            style = CadenTheme.type.metadata,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A stand-in for a file with no picture of its own: page lines, a sheet grid or a book cover. */
@Composable
private fun DrawnPreview(kind: FileKind, name: String, modifier: Modifier = Modifier) {
    when (kind) {
        FileKind.XLSX, FileKind.XLS, FileKind.CSV -> SheetLines(modifier)
        FileKind.EPUB -> BookCover(name = name.substringBeforeLast('.'), kind = kind, modifier = modifier)
        FileKind.PDF, FileKind.DOCX, FileKind.DOC, FileKind.TXT, FileKind.PPTX -> PageLines(kind.tileColor(), modifier)
    }
}

/** A title line in the type colour, then lines of grey "text". */
@Composable
private fun PageLines(titleColor: Color, modifier: Modifier = Modifier) {
    val line = CadenTheme.colors.paperGrid
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = CadenDimens.PreviewDocSide),
        verticalArrangement = Arrangement.spacedBy(CadenDimens.PreviewLineGap),
    ) {
        PreviewLine(titleColor, CadenDimens.PreviewTitleLine, TITLE_WIDTH)
        LINE_WIDTHS.forEach { width -> PreviewLine(line, CadenDimens.PreviewLine, width) }
    }
}

@Composable
private fun PreviewLine(color: Color, height: Dp, width: Float) {
    Box(
        Modifier
            .fillMaxWidth(width)
            .height(height)
            .clip(CadenShapes.ProgressBar)
            .background(color),
    )
}

/** A header band and a cell grid, like the top-left corner of a spreadsheet. */
@Composable
private fun SheetLines(modifier: Modifier = Modifier) {
    val colors = CadenTheme.colors
    Canvas(
        modifier
            .fillMaxWidth()
            .padding(horizontal = CadenDimens.PreviewSheetSide),
    ) {
        val header = CadenDimens.PreviewSheetHeader.toPx()
        val cellW = CadenDimens.PreviewSheetCellWidth.toPx()
        val cellH = CadenDimens.PreviewSheetCellHeight.toPx()
        val stroke = CadenDimens.PreviewGridLine.toPx()
        drawRect(colors.paperHeader, size = Size(size.width, header))
        var y = header
        while (y <= size.height) {
            drawRect(colors.paperGrid, topLeft = Offset(0f, y), size = Size(size.width, stroke))
            y += cellH
        }
        var x = 0f
        while (x <= size.width) {
            drawRect(colors.paperGrid, topLeft = Offset(x, header), size = Size(stroke, size.height - header))
            x += cellW
        }
    }
}

/** The book's name, on the cover in the EPUB colour that the card fills in behind it. */
@Composable
private fun BookCover(name: String, kind: FileKind, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = CadenDimens.PreviewCoverPadding, end = CadenDimens.PreviewCoverPadding)
            .padding(bottom = CadenDimens.PreviewCoverPadding),
    ) {
        Text(
            text = name,
            style = CadenTheme.type.coverTitle,
            color = kind.onTileColor(),
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** How far through the file is, along the foot of the preview. */
@Composable
private fun BoxScope.ProgressFoot(progress: Float, color: Color) {
    Box(
        Modifier
            .align(Alignment.BottomStart)
            .fillMaxWidth()
            .height(CadenDimens.ProgressBarHeight)
            .background(CadenTheme.colors.paperGrid),
    ) {
        Box(
            Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .height(CadenDimens.ProgressBarHeight)
                .background(color),
        )
    }
}

private const val TITLE_WIDTH = 0.55f
private val LINE_WIDTHS = listOf(1f, 0.88f, 1f, 0.72f, 1f, 0.8f)
