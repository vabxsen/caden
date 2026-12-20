package com.vabxsen.caden.viewer.pdf

import android.graphics.PointF
import android.graphics.RectF
import android.net.Uri
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import com.vabxsen.caden.R
import com.vabxsen.caden.data.db.MarkColor
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenShapes
import com.vabxsen.caden.ui.theme.CadenTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** A link on a page: its boxes (page points) and where it goes. */
@Immutable
class PdfLink(val bounds: List<RectF>, val target: PdfLinkTarget)

/** Where a link goes. */
sealed interface PdfLinkTarget {
    /** Page [page] (0-based) of this document, [y] points from the top of that page (null: its top). */
    @Immutable
    data class Page(val page: Int, val y: Float?) : PdfLinkTarget

    /** A web, email or other address. Caden shows it and asks before handing it to another app. */
    @Immutable
    data class Address(val uri: Uri) : PdfLinkTarget
}

/** Text selected on one page: what it says and its boxes (one per line), in page points. */
@Immutable
class PdfTextSelection(val page: Int, val text: String, val boxes: List<RectF>) {
    /** Where the start handle hangs: the bottom-left corner of the first box. */
    val startCorner: PointF get() = boxes.first().let { PointF(it.left, it.bottom) }

    /** Where the end handle hangs: the bottom-right corner of the last box. */
    val endCorner: PointF get() = boxes.last().let { PointF(it.right, it.bottom) }

    /** Just inside the first and last letters: the ends to select between when the other end moves. */
    internal val startInside: PointF get() = boxes.first().let { PointF(it.left + INSIDE, it.centerY()) }
    internal val endInside: PointF get() = boxes.last().let { PointF(it.right - INSIDE, it.centerY()) }

    /** All the boxes together. */
    val bounds: RectF get() = RectF(boxes.first()).apply { boxes.forEach { union(it) } }

    private companion object {
        const val INSIDE = 0.5f
    }
}

/**
 * The text selection in a PDF view: a long press picks a word, the two handles move either end, and the selection
 * stays on its page (Android's PDF APIs select within one page). Selecting runs on the render thread through
 * [run], newest request first, so dragging a handle never queues up stale work.
 */
@Stable
internal class PdfSelectionState(private val loader: PdfPageLoader) {

    var selection by mutableStateOf<PdfTextSelection?>(null)
        private set

    /** A handle is held down. */
    var dragging by mutableStateOf(false)
        private set

    private class Request(val generation: Int, val page: Int, val start: PointF, val end: PointF, val word: Boolean)

    private val requests = MutableStateFlow<Request?>(null)

    /** Bumped by every new selection and by [clear], so a late answer to an old request is dropped. */
    private var generation = 0
    private var startPoint = PointF()
    private var endPoint = PointF()

    /** Answers selection requests until cancelled. Run it in a `LaunchedEffect`. */
    suspend fun run() {
        // A StateFlow drops values the collector didn't get to: only the latest drag position is selected.
        requests.filterNotNull().collect { request ->
            val result = loader.document.select(request.page, request.start, request.end)
            if (request.generation != generation) return@collect
            if (result == null) {
                // Nothing at a long-pressed spot (a picture, a margin): no selection. A drag keeps the last one.
                if (request.word) selection = null
                return@collect
            }
            if (request.word) {
                startPoint = result.startInside
                endPoint = result.endInside
            }
            selection = result
        }
    }

    /** Selects the word at [point] (page points) on [page]. */
    fun selectWordAt(page: Int, point: PointF) {
        generation++
        requests.value = Request(generation, page, point, point, word = true)
    }

    /** Where the start ([start]) or end of the selection is anchored, in page points. */
    fun anchor(start: Boolean): PointF = PointF().apply { set(if (start) startPoint else endPoint) }

    fun startDrag() {
        dragging = true
    }

    /** Moves the start ([start]) or end of the selection to [point] (page points). */
    fun moveHandle(start: Boolean, point: PointF) {
        val page = selection?.page ?: return
        if (start) startPoint = point else endPoint = point
        requests.value = Request(generation, page, PointF(startPoint.x, startPoint.y), PointF(endPoint.x, endPoint.y), word = false)
    }

    fun endDrag() {
        dragging = false
    }

    fun clear() {
        generation++
        requests.value = null
        selection = null
        dragging = false
    }
}

/** A touch turned into a page: page [page], at [point] (page points). [pointsPerPx] converts screen pixels. */
internal class PdfPageHit(val page: Int, val point: PointF, val pointsPerPx: Float)

/**
 * Where each page on screen is drawn, so a touch on the list or pager can be turned into a page and a point on
 * it, and a box on a page into a spot on screen, whatever the zoom.
 */
@Stable
internal class PdfPageSpots {
    private class Spot(val coordinates: LayoutCoordinates, val size: PageSize)

    private val pages = HashMap<Int, Spot>()

    fun place(index: Int, coordinates: LayoutCoordinates, size: PageSize) {
        pages[index] = Spot(coordinates, size)
    }

    fun forget(index: Int, coordinates: LayoutCoordinates?) {
        if (coordinates == null || pages[index]?.coordinates === coordinates) pages.remove(index)
    }

    /** True while page [index] is laid out on screen. */
    fun isPlaced(index: Int): Boolean = pages[index]?.coordinates?.isAttached == true

    /** The page under [position], given in [from]'s coordinates; null between pages. */
    fun hit(from: LayoutCoordinates, position: Offset): PdfPageHit? {
        if (!from.isAttached) return null
        for ((index, spot) in pages) {
            val coordinates = spot.coordinates
            if (!coordinates.isAttached) continue
            val width = coordinates.size.width
            val height = coordinates.size.height
            if (width <= 0 || height <= 0) continue
            val local = coordinates.localPositionOf(from, position)
            if (local.x < 0f || local.y < 0f || local.x > width || local.y > height) continue
            val pointsPerLocal = spot.size.width / width.toFloat()
            // How far one screen pixel goes on the page at this zoom, measured rather than assumed.
            val step = (coordinates.localPositionOf(from, position + Offset(1f, 0f)) - local).getDistance()
            return PdfPageHit(index, PointF(local.x * pointsPerLocal, local.y * pointsPerLocal), pointsPerLocal * step)
        }
        return null
    }

    /**
     * The middle of what shows of page [index] between [top] and [bottom] (in [from]'s coordinates), in page points;
     * null while it is off screen.
     */
    fun visibleCentre(from: LayoutCoordinates, index: Int, top: Float, bottom: Float): PointF? {
        val size = pages[index]?.size ?: return null
        val box = boxIn(from, index, RectF(0f, 0f, size.width.toFloat(), size.height.toFloat())) ?: return null
        val visibleTop = maxOf(box.top, top)
        val visibleBottom = minOf(box.bottom, bottom)
        val left = maxOf(box.left, 0f)
        val right = minOf(box.right, from.size.width.toFloat())
        if (visibleTop >= visibleBottom || left >= right) return null
        return hit(from, Offset((left + right) / 2f, (visibleTop + visibleBottom) / 2f))?.takeIf { it.page == index }?.point
    }

    /** [box] (page points on page [index]) in [to]'s coordinates, or null while that page is off screen. */
    fun boxIn(to: LayoutCoordinates, index: Int, box: RectF): Rect? {
        val spot = pages[index] ?: return null
        val coordinates = spot.coordinates
        if (!coordinates.isAttached || !to.isAttached || spot.size.width <= 0) return null
        val scale = coordinates.size.width / spot.size.width.toFloat()
        val topLeft = to.localPositionOf(coordinates, Offset(box.left * scale, box.top * scale))
        val bottomRight = to.localPositionOf(coordinates, Offset(box.right * scale, box.bottom * scale))
        return Rect(topLeft, bottomRight)
    }
}

/** Draws [selection]'s boxes on a page drawn [pageWidthPoints] points wide into this scope's width. */
internal fun DrawScope.drawSelection(selection: PdfTextSelection, pageWidthPoints: Int, color: Color) {
    if (pageWidthPoints <= 0) return
    val scale = size.width / pageWidthPoints
    selection.boxes.forEach { box ->
        drawRect(color, Offset(box.left * scale, box.top * scale), Size(box.width() * scale, box.height() * scale))
    }
}

/**
 * The two selection handles, laid over the page they belong to (this fills the page box). They keep their size on
 * screen at any [zoom] (the page is drawn [zoom] times larger), and dragging one moves that end of the selection.
 */
@Composable
internal fun SelectionHandles(
    selection: PdfTextSelection,
    state: PdfSelectionState,
    pageWidthPoints: Int,
    zoom: Float,
    modifier: Modifier = Modifier,
) {
    val color = CadenTheme.colors.accent
    BoxWithConstraints(modifier) {
        val pageWidthPx = constraints.maxWidth
        if (pageWidthPx <= 0 || pageWidthPoints <= 0) return@BoxWithConstraints
        // Page pixels per point, and back.
        val scale = pageWidthPx / pageWidthPoints.toFloat()
        SelectionHandle(start = true, corner = selection.startCorner, scale, zoom, color, state)
        SelectionHandle(start = false, corner = selection.endCorner, scale, zoom, color, state)
    }
}

/**
 * One handle: a drop with its point at [corner] (page points; [scale] page pixels each). The touch area is
 * [CadenDimens.MinTouchTarget] on screen, hanging below the point and centred on the drop.
 */
@Composable
private fun SelectionHandle(start: Boolean, corner: PointF, scale: Float, zoom: Float, color: Color, state: PdfSelectionState) {
    Box(
        modifier = Modifier
            .layout { measurable, _ ->
                val touch = (CadenDimens.MinTouchTarget.toPx() / zoom).roundToInt().coerceAtLeast(1)
                val radius = CadenDimens.SelectionHandle.toPx() / 2f / zoom
                val centreX = corner.x * scale + if (start) -radius else radius
                val placeable = measurable.measure(Constraints.fixed(touch, touch))
                layout(0, 0) {
                    placeable.place(IntOffset((centreX - touch / 2f).roundToInt(), (corner.y * scale).roundToInt()))
                }
            }
            .pointerInput(state, start, scale) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    state.startDrag()
                    val origin = state.anchor(start)
                    var moved = Offset.Zero
                    try {
                        // Touches arrive in page pixels (this box isn't scaled), so points are pixels / scale.
                        drag(down.id) { change ->
                            moved += change.positionChange()
                            change.consume()
                            state.moveHandle(start, PointF(origin.x + moved.x / scale, origin.y + moved.y / scale))
                        }
                    } finally {
                        state.endDrag()
                    }
                }
            }
            .drawBehind {
                // A circle with one square corner: the corner is the point, up and towards the selected text.
                val radius = CadenDimens.SelectionHandle.toPx() / 2f / zoom
                val centre = Offset(size.width / 2f, radius)
                drawCircle(color, radius, centre)
                val cornerLeft = if (start) centre.x else centre.x - radius
                drawRect(color, Offset(cornerLeft, 0f), Size(radius, radius))
            },
    )
}

/**
 * The bar over a selection: Copy, then (where highlights can be added) the four highlight colours and Note. With the
 * Mark up panel's Highlight or Note tool ([tool]) it offers just that, in the panel's colour ([toolColor]). It sits
 * above the selected text (below it when there's no room under [topLimit]) and stays within the screen. Shown only
 * while nothing moves; [rect] is the selection on screen.
 */
@Composable
internal fun SelectionToolbar(
    rect: Rect,
    topLimit: Float,
    onCopy: () -> Unit,
    onHighlight: ((MarkColor) -> Unit)?,
    onNote: (() -> Unit)?,
    modifier: Modifier = Modifier,
    tool: MarkupTool? = null,
    toolColor: MarkColor = MarkColor.YELLOW,
) {
    val colors = CadenTheme.colors
    Box(
        modifier = modifier.layout { measurable, constraints ->
            val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
            val gap = CadenDimens.SelectionToolbarGap.toPx()
            val handle = CadenDimens.MinTouchTarget.toPx()
            val maxX = (constraints.maxWidth - placeable.width).toFloat().coerceAtLeast(0f)
            val maxY = (constraints.maxHeight - placeable.height).toFloat().coerceAtLeast(0f)
            val x = (rect.center.x - placeable.width / 2f).coerceIn(0f, maxX)
            val above = rect.top - gap - placeable.height
            val y = if (above >= topLimit) above else (rect.bottom + handle + gap).coerceAtMost(maxY)
            layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(x.roundToInt(), y.roundToInt()) }
        },
    ) {
        Row(
            modifier = Modifier
                .clip(CadenShapes.Pill)
                .background(colors.surface)
                .border(CadenDimens.FieldBorderWidth, colors.border, CadenShapes.Pill),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ToolbarButton(text = stringResource(R.string.pdf_copy), onClick = onCopy)
            when {
                tool == MarkupTool.HIGHLIGHT && onHighlight != null -> {
                    ToolbarDivider()
                    ToolbarButton(
                        text = stringResource(R.string.markup_highlight),
                        onClick = { onHighlight(toolColor) },
                        dot = colors.highlight(toolColor),
                    )
                }
                tool == MarkupTool.NOTE && onNote != null -> {
                    ToolbarDivider()
                    ToolbarButton(text = stringResource(R.string.selection_add_note), onClick = onNote, dot = colors.highlight(toolColor))
                }
                else -> {
                    if (onHighlight != null) {
                        ToolbarDivider()
                        MarkColor.entries.forEach { color ->
                            MarkSwatch(color = color, chosen = false, onClick = { onHighlight(color) })
                        }
                    }
                    if (onNote != null) {
                        ToolbarDivider()
                        ToolbarButton(text = stringResource(R.string.mark_note), onClick = onNote)
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolbarDivider() {
    Box(
        modifier = Modifier
            .width(CadenDimens.ToolbarDivider)
            .height(CadenDimens.ToolbarDividerHeight)
            .background(CadenTheme.colors.border),
    )
}

/** A text button in the selection bar; [dot] shows the colour it will use. */
@Composable
private fun ToolbarButton(text: String, onClick: () -> Unit, dot: Color? = null) {
    Row(
        modifier = Modifier
            .heightIn(min = CadenDimens.MinTouchTarget)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = CadenDimens.SelectionToolbarPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot != null) {
            Box(
                Modifier
                    .size(CadenDimens.MarkSwatch)
                    .clip(CadenShapes.Pill)
                    .background(dot),
            )
            Spacer(Modifier.width(CadenDimens.LabelGap))
        }
        Text(text = text, style = CadenTheme.type.button, color = CadenTheme.colors.textPrimary, maxLines = 1)
    }
}

/** Holds a layout's coordinates, set as it is placed (not state: read only in callbacks and later passes). */
internal class CoordinatesRef {
    var coordinates: LayoutCoordinates? = null
}

/**
 * A tap on the pages at [position] (in [area]'s coordinates), allowing [slopPx] screen pixels around what it hits:
 * a placed signature, a highlight, a form field that can be filled in, then a link, else [onPlainTap]. Links and
 * fields are usually read already; if not, they are read first. [look] gives the page's marks and signatures.
 */
internal fun CoroutineScope.tapPage(
    loader: PdfPageLoader,
    spots: PdfPageSpots,
    area: CoordinatesRef,
    position: Offset,
    slopPx: Float,
    look: PdfLook,
    markup: PdfMarkupHooks?,
    onLink: (PdfLinkTarget) -> Unit,
    onPlainTap: () -> Unit,
) {
    val from = area.coordinates
    val hit = from?.let { spots.hit(it, position) }
    if (hit == null) {
        onPlainTap()
        return
    }
    val slop = slopPx * hit.pointsPerPx
    if (markup != null) {
        look.signatures[hit.page]?.signatureAt(hit.point, slop)?.let {
            markup.onSignature(it.id)
            return
        }
        look.marks[hit.page]?.markAt(hit.point, slop)?.let {
            markup.onMark(it.id)
            return
        }
    }
    launch {
        if (markup != null) {
            // Fields need a firmer touch than links: only the field itself, as they often sit side by side.
            loader.fieldAt(hit.page, hit.point, 0f)
                ?.takeIf { it.type != PdfFieldType.SIGNATURE || markup.canSign }
                ?.let {
                    markup.onField(it)
                    return@launch
                }
        }
        val link = loader.linkAt(hit.page, hit.point, slop)
        if (link != null) onLink(link.target) else onPlainTap()
    }
}

/** A long press at [position] (in [area]'s coordinates): selects the word there. False if there's no page or text. */
internal fun selectAt(
    loader: PdfPageLoader,
    selection: PdfSelectionState,
    spots: PdfPageSpots,
    area: CoordinatesRef,
    position: Offset,
): Boolean {
    if (!loader.document.hasTextLayer || selection.dragging) return false
    val hit = area.coordinates?.let { spots.hit(it, position) } ?: return false
    selection.selectWordAt(hit.page, hit.point)
    return true
}

/** True while an accessibility service (a screen reader, Select to Speak) is on; follows changes. */
@Composable
internal fun rememberAccessibilityOn(): Boolean {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(AccessibilityManager::class.java) }
    var on by remember(manager) { mutableStateOf(manager?.isEnabled == true) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.AccessibilityStateChangeListener { on = it }
        manager?.addAccessibilityStateChangeListener(listener)
        onDispose { manager?.removeAccessibilityStateChangeListener(listener) }
    }
    return on
}
