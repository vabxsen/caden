package com.vabxsen.caden.viewer.pdf

import android.graphics.PointF
import android.graphics.RectF
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import com.vabxsen.caden.data.db.MarkColor
import com.vabxsen.caden.data.markup.Signature
import com.vabxsen.caden.ui.theme.CadenColors
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenTheme
import kotlin.math.hypot

/** A highlight as the pages draw it: its boxes in page points, and whether it has a note. */
@Immutable
class PageMark(val id: Long, val page: Int, val color: MarkColor, val boxes: List<RectF>, val hasNote: Boolean)

/**
 * A signature placed on page [page] at [bounds] (page points). It stays while the file is open; "Save a copy"
 * writes it into the copy.
 */
@Immutable
data class PlacedSignature(val id: Int, val page: Int, val bounds: RectF, val signature: Signature)

/** What a tap on the pages can reach, besides links (the view model's callbacks). */
class PdfMarkupHooks(
    /** Highlights and notes can be added from a selection. */
    val canMark: Boolean,
    /** Signatures can be placed, so signature boxes take a tap. */
    val canSign: Boolean,
    val onHighlight: (PdfTextSelection, MarkColor) -> Unit,
    val onNote: (PdfTextSelection) -> Unit,
    /** A highlight ([PageMark.id]) was tapped. */
    val onMark: (Long) -> Unit,
    /** A placed signature ([PlacedSignature.id]) was tapped. */
    val onSignature: (Int) -> Unit,
    /** A form field that can be filled in was tapped. */
    val onField: (PdfFormField) -> Unit,
    /** The Mark up panel's chosen tool while it is open (read in composition: it is state). */
    val tool: () -> MarkupTool? = { null },
    /** The colour new highlights and notes get from the Mark up panel. */
    val color: () -> MarkColor = { MarkColor.YELLOW },
)

/** The highlight on [page]'s marks under [point] (page points), allowing [slop] points; the newest wins. */
internal fun List<PageMark>.markAt(point: PointF, slop: Float): PageMark? =
    lastOrNull { mark -> mark.boxes.any { box -> distanceTo(box, point) <= slop } }

/** The placed signature under [point] (page points), allowing [slop] points; the newest wins. */
internal fun List<PlacedSignature>.signatureAt(point: PointF, slop: Float): PlacedSignature? =
    lastOrNull { distanceTo(it.bounds, point) <= slop }

/** How far [point] is from [box] (0 inside it). */
internal fun distanceTo(box: RectF, point: PointF): Float {
    val dx = maxOf(box.left - point.x, 0f, point.x - box.right)
    val dy = maxOf(box.top - point.y, 0f, point.y - box.bottom)
    return hypot(dx, dy)
}

/**
 * Draws [marks] on a page drawn [pageWidthPoints] points wide into this scope's width: a wash over each line, and
 * for a highlight with a note, a note mark ([badge], [badgePx] across) in the page's right margin, level with the
 * highlight's last line, so it covers no text.
 */
internal fun DrawScope.drawMarks(marks: List<PageMark>, pageWidthPoints: Int, colors: CadenColors, badge: Painter, badgePx: Float) {
    if (pageWidthPoints <= 0) return
    val scale = size.width / pageWidthPoints
    marks.forEach { mark ->
        val wash = colors.highlightWash(mark.color)
        mark.boxes.forEach { box ->
            drawRect(wash, Offset(box.left * scale, box.top * scale), Size(box.width() * scale, box.height() * scale))
        }
    }
    marks.forEach { mark ->
        val last = mark.boxes.lastOrNull() ?: return@forEach
        if (!mark.hasNote) return@forEach
        val centre = Offset(size.width - badgePx, last.centerY() * scale)
        drawCircle(colors.highlight(mark.color), badgePx / 2f, centre)
        val icon = badgePx * NOTE_ICON_FRACTION
        translate(centre.x - icon / 2f, centre.y - icon / 2f) {
            with(badge) { draw(Size(icon, icon), colorFilter = ColorFilter.tint(colors.onPaper)) }
        }
    }
}

/** The note icon fills this much of its badge. */
private const val NOTE_ICON_FRACTION = 0.6f

/**
 * A faint wash over the form fields that can be filled in, so it is clear where to tap; signature boxes only where
 * signatures can be placed ([canSign]).
 */
internal fun DrawScope.drawFields(fields: List<PdfFormField>, pageWidthPoints: Int, color: Color, canSign: Boolean) {
    if (pageWidthPoints <= 0) return
    val scale = size.width / pageWidthPoints
    fields.forEach { field ->
        if (!field.fillable || (field.type == PdfFieldType.SIGNATURE && !canSign)) return@forEach
        val box = field.bounds
        drawRect(color, Offset(box.left * scale, box.top * scale), Size(box.width() * scale, box.height() * scale))
    }
}

/** Draws placed [signatures] on a page drawn [pageWidthPoints] points wide, in [ink]. */
internal fun DrawScope.drawSignatures(signatures: List<PlacedSignature>, pageWidthPoints: Int, ink: Color) {
    if (pageWidthPoints <= 0) return
    val scale = size.width / pageWidthPoints
    signatures.forEach { placed ->
        val box = placed.bounds
        drawSignature(placed.signature, Rect(box.left * scale, box.top * scale, box.right * scale, box.bottom * scale), ink)
    }
}

/** Draws [signature] fitted to [rect] (this scope's pixels), with a round pen. */
internal fun DrawScope.drawSignature(signature: Signature, rect: Rect, ink: Color) {
    val width = signature.strokeWidth * rect.height
    if (width <= 0f) return
    val stroke = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)
    signature.strokes.forEach { points ->
        if (points.size < 2) return@forEach
        if (points.size < 4) {
            drawCircle(ink, width / 2f, Offset(rect.left + points[0] * rect.width, rect.top + points[1] * rect.height))
        } else {
            drawPath(strokePath(points, rect), ink, style = stroke)
        }
    }
}

/** A stroke's points (x, y pairs from 0 to 1) as a smooth path through [rect]: curves between the midpoints. */
internal fun strokePath(points: List<Float>, rect: Rect): Path {
    fun x(i: Int) = rect.left + points[i * 2] * rect.width
    fun y(i: Int) = rect.top + points[i * 2 + 1] * rect.height
    val count = points.size / 2
    return Path().apply {
        moveTo(x(0), y(0))
        if (count == 2) {
            lineTo(x(1), y(1))
            return@apply
        }
        for (i in 1 until count - 1) {
            quadraticTo(x(i), y(i), (x(i) + x(i + 1)) / 2f, (y(i) + y(i + 1)) / 2f)
        }
        lineTo(x(count - 1), y(count - 1))
    }
}

/**
 * A signature being placed on page [page]: [bounds] (page points) moves and resizes until the user places it.
 * [field] is the signature box it was started from, if any. [existingId] is the placed signature being moved, if
 * this isn't a new one.
 */
@Stable
class SignaturePlacementState(
    val page: Int,
    val signature: Signature,
    val field: RectF?,
    start: RectF?,
    val existingId: Int? = null,
) {
    var bounds by mutableStateOf(start)
        internal set

    companion object {
        /** A new signature is this much of the page's width across, unless it fills a signature box. */
        const val START_WIDTH_FRACTION = 0.3f

        /** The smallest a signature can be made, in points across. */
        const val MIN_WIDTH_POINTS = 24f

        /**
         * Where a signature starts on a page of [size]: fitted inside [field] if there is one, else
         * [START_WIDTH_FRACTION] of the page across, centred on [centre] (page points; the page's middle if null),
         * and kept on the page.
         */
        fun startBounds(signature: Signature, size: PageSize, field: RectF?, centre: PointF?): RectF {
            val aspect = signature.aspectRatio
            if (field != null && field.width() > 0f && field.height() > 0f) {
                val width = minOf(field.width(), field.height() * aspect)
                val height = width / aspect
                val left = field.centerX() - width / 2f
                val top = field.centerY() - height / 2f
                return RectF(left, top, left + width, top + height)
            }
            val pageWidth = size.width.toFloat()
            val pageHeight = size.height.toFloat()
            var width = (pageWidth * START_WIDTH_FRACTION).coerceAtLeast(MIN_WIDTH_POINTS)
            var height = width / aspect
            if (height > pageHeight / 2f) {
                height = pageHeight / 2f
                width = height * aspect
            }
            val cx = centre?.x ?: (pageWidth / 2f)
            val cy = centre?.y ?: (pageHeight / 2f)
            val left = (cx - width / 2f).coerceIn(0f, (pageWidth - width).coerceAtLeast(0f))
            val top = (cy - height / 2f).coerceIn(0f, (pageHeight - height).coerceAtLeast(0f))
            return RectF(left, top, left + width, top + height)
        }
    }
}

/**
 * The signature being placed, over the page it is on (this fills the page box): drag it to move it, drag its
 * corner to resize it. Touches elsewhere on the page pass through (scrolling, zooming). The frame and corner keep
 * their size on screen at any [zoom].
 */
@Composable
internal fun SignaturePlacementBox(state: SignaturePlacementState, size: PageSize, zoom: Float, modifier: Modifier = Modifier) {
    val colors = CadenTheme.colors
    BoxWithConstraints(modifier) {
        val pageWidthPx = constraints.maxWidth
        if (pageWidthPx <= 0 || size.width <= 0 || size.height <= 0) return@BoxWithConstraints
        // Page pixels per point.
        val scale = pageWidthPx / size.width.toFloat()
        Box(
            modifier = Modifier
                .matchParentSize()
                .pointerInput(state, scale, zoom) {
                    val reach = CadenDimens.MinTouchTarget.toPx() / 2f / zoom
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val start = state.bounds ?: return@awaitEachGesture
                        val at = down.position
                        val corner = Offset(start.right * scale, start.bottom * scale)
                        val resizing = (at - corner).getDistance() <= reach
                        val inside = at.x >= start.left * scale && at.x <= start.right * scale &&
                            at.y >= start.top * scale && at.y <= start.bottom * scale
                        if (!resizing && !inside) return@awaitEachGesture
                        down.consume()
                        var moved = Offset.Zero
                        drag(down.id) { change ->
                            moved += change.positionChange()
                            change.consume()
                            state.bounds = if (resizing) {
                                resized(start, moved.x / scale, state.signature.aspectRatio, size)
                            } else {
                                movedBy(start, moved.x / scale, moved.y / scale, size)
                            }
                        }
                    }
                }
                .drawBehind {
                    val bounds = state.bounds ?: return@drawBehind
                    val rect = Rect(bounds.left * scale, bounds.top * scale, bounds.right * scale, bounds.bottom * scale)
                    drawSignature(state.signature, rect, colors.onPaper)
                    val frame = CadenDimens.SignatureFrame.toPx() / zoom
                    drawRect(colors.accent, rect.topLeft, rect.size, style = Stroke(width = frame))
                    drawCircle(colors.accent, CadenDimens.SignatureHandle.toPx() / 2f / zoom, rect.bottomRight)
                },
        )
    }
}

/** [start] moved by [dx], [dy] points, kept on a page of [size]. */
private fun movedBy(start: RectF, dx: Float, dy: Float, size: PageSize): RectF {
    val left = (start.left + dx).coerceIn(0f, (size.width - start.width()).coerceAtLeast(0f))
    val top = (start.top + dy).coerceIn(0f, (size.height - start.height()).coerceAtLeast(0f))
    return RectF(left, top, left + start.width(), top + start.height())
}

/** [start] made [dx] points wider (narrower if negative), keeping its shape, its top-left corner and the page. */
private fun resized(start: RectF, dx: Float, aspect: Float, size: PageSize): RectF {
    val maxWidth = minOf(size.width - start.left, (size.height - start.top) * aspect)
    val width = (start.width() + dx).coerceIn(SignaturePlacementState.MIN_WIDTH_POINTS.coerceAtMost(maxWidth), maxWidth)
    return RectF(start.left, start.top, start.left + width, start.top + width / aspect)
}
