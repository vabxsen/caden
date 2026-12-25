package com.vabxsen.caden.viewer.pdf

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt

/** Zoom limits and the double-tap level from the spec. */
object PdfZoomLevels {
    const val MIN = 1f
    const val MAX = 5f
    const val DOUBLE_TAP = 2.5f

    /** After zooming stops for this long, visible pages are rendered again at the new sharpness. */
    const val SETTLE_MS = 200L

    /** Double-tap: zoomed in anywhere goes back to 1×, 1× goes to [DOUBLE_TAP]. */
    fun doubleTapTarget(zoom: Float): Float = if (zoom > MIN + 0.01f) MIN else DOUBLE_TAP
}

/**
 * Zoom for the vertical page list. The list is laid out [zoom] times shorter and drawn [zoom] times larger
 * from its top-left corner, so its own scrolling keeps working (touches arrive in its unscaled space) and
 * vertical movement stays a list scroll. Sideways movement is [panX], in screen pixels.
 */
@Stable
class ListZoomState(initialZoom: Float, initialPanFraction: Float) {

    var zoom by mutableFloatStateOf(initialZoom.coerceIn(PdfZoomLevels.MIN, PdfZoomLevels.MAX))
        private set

    var panX by mutableFloatStateOf(0f)
        private set

    /** True while fingers are pinching or a double-tap zoom is animating. */
    var gestureActive by mutableStateOf(false)

    private var viewportWidth by mutableIntStateOf(0)
    private var pendingPanFraction: Float? = initialPanFraction

    val maxPanX: Float get() = viewportWidth * (zoom - 1f)

    /** How far across the zoomed page the view is (0 = left edge, 1 = right edge). */
    val panFraction: Float get() = if (maxPanX > 0f) panX / maxPanX else 0f

    /** The list's width changed (layout, rotation): keep the same spot across. */
    fun onViewportWidth(width: Int) {
        if (width == viewportWidth) return
        val fraction = pendingPanFraction ?: panFraction
        pendingPanFraction = null
        viewportWidth = width
        panX = (fraction * maxPanX).coerceIn(0f, maxPanX)
    }

    /**
     * Zooms to [target], keeping the point under [focus] (screen pixels) still. [topPadding] is the space
     * above the first page in screen pixels. Returns how far the list must scroll (in its own units) to keep
     * the focus still vertically.
     */
    fun zoomTo(target: Float, focus: Offset, topPadding: Float): Float {
        val old = zoom
        val new = target.coerceIn(PdfZoomLevels.MIN, PdfZoomLevels.MAX)
        if (new == old) return 0f
        zoom = new
        panX = ((panX + focus.x) / old * new - focus.x).coerceIn(0f, maxPanX)
        val y = focus.y - topPadding
        return y / old - y / new
    }

    /** Moves sideways by a finger movement of [delta] pixels; returns how much of it was used. */
    fun panBy(delta: Float): Float {
        val old = panX
        panX = (panX - delta).coerceIn(0f, maxPanX)
        return old - panX
    }

    /** Puts [x] (screen pixels at 1×, from the list's left edge) in the middle of the screen. */
    fun centreOn(x: Float) {
        panX = (x * zoom - viewportWidth / 2f).coerceIn(0f, maxPanX)
    }
}

/**
 * Zoom for one page in horizontal mode: scaled around the middle of the screen and panned both ways.
 * [page] is the page it belongs to; other pages show at 1×.
 */
@Stable
class PageZoomState {
    var page by mutableIntStateOf(-1)
        private set
    var zoom by mutableFloatStateOf(PdfZoomLevels.MIN)
        private set
    var panX by mutableFloatStateOf(0f)
        private set
    var panY by mutableFloatStateOf(0f)
        private set
    var gestureActive by mutableStateOf(false)

    val zoomed: Boolean get() = zoom > PdfZoomLevels.MIN + 0.01f

    /** The room pages are fitted into, and its middle measured down the screen (see [onRoomChanged]). */
    private var room: Size? = null
    private var roomMiddle = 0f

    /**
     * Pages are now fitted into [viewport], whose middle is [middle] pixels down the screen; [fitted] is the size of
     * [page] at 1× in a given room. A zoomed page stays the same size on screen and in the same spot when a panel
     * takes some of the room or gives it back, as far as the new room allows.
     */
    fun onRoomChanged(viewport: Size, middle: Float, fitted: (Size) -> Size) {
        val before = room
        val middleBefore = roomMiddle
        room = viewport
        roomMiddle = middle
        if (before == null || !zoomed || (before == viewport && middleBefore == middle)) return
        val was = fitted(before)
        val now = fitted(viewport)
        // Only a panel: a new width is a turned or resized window, where the page is fitted afresh.
        if (before.width == viewport.width && was.height > 0f && now.height > 0f) {
            val new = (zoom * was.height / now.height).coerceIn(PdfZoomLevels.MIN, PdfZoomLevels.MAX)
            val growth = new * now.height / (zoom * was.height)
            zoom = new
            panX *= growth
            panY = (middleBefore + panY - middle) * growth
        }
        clamp(now.width, now.height, viewport)
    }

    /** Back to 1× (the page changed). */
    fun reset(newPage: Int) {
        page = newPage
        zoom = PdfZoomLevels.MIN
        panX = 0f
        panY = 0f
    }

    /**
     * Zooms page [index] to [target] around [focus], measured from the middle of the [viewport]; the page is
     * [pageWidth] × [pageHeight] pixels at 1×.
     */
    fun zoomTo(index: Int, target: Float, focus: Offset, pageWidth: Float, pageHeight: Float, viewport: Size) {
        if (index != page) reset(index)
        val old = zoom
        val new = target.coerceIn(PdfZoomLevels.MIN, PdfZoomLevels.MAX)
        zoom = new
        panX = focus.x - (focus.x - panX) * new / old
        panY = focus.y - (focus.y - panY) * new / old
        clamp(pageWidth, pageHeight, viewport)
    }

    fun panBy(delta: Offset, pageWidth: Float, pageHeight: Float, viewport: Size) {
        panX += delta.x
        panY += delta.y
        clamp(pageWidth, pageHeight, viewport)
    }

    private fun clamp(pageWidth: Float, pageHeight: Float, viewport: Size) {
        val maxX = ((pageWidth * zoom - viewport.width) / 2f).coerceAtLeast(0f)
        val maxY = ((pageHeight * zoom - viewport.height) / 2f).coerceAtLeast(0f)
        panX = panX.coerceIn(-maxX, maxX)
        panY = panY.coerceIn(-maxY, maxY)
    }

    /** A width and height in pixels. */
    data class Size(val width: Float, val height: Float)
}

/**
 * Lays the list out [ListZoomState.zoom] times shorter, then draws it that much larger from the top-left
 * corner, shifted left by the pan.
 */
fun Modifier.zoomedList(state: ListZoomState): Modifier = layout { measurable, constraints ->
    val width = constraints.maxWidth
    val height = constraints.maxHeight
    val zoom = state.zoom
    val placeable = measurable.measure(Constraints.fixed(width, (height / zoom).roundToInt().coerceAtLeast(1)))
    layout(width, height) {
        placeable.placeWithLayer(0, 0) {
            transformOrigin = TransformOrigin(0f, 0f)
            scaleX = zoom
            scaleY = zoom
            translationX = -state.panX
        }
    }
}

/**
 * Pinch to zoom. Watches touches before the content does, and takes them once two fingers are down so
 * the list or pager doesn't also scroll. With [panWithOneFinger] (a zoomed page in horizontal mode),
 * one finger pans too.
 *
 * @param onTransform the centroid, its movement and the zoom factor since the last event.
 */
fun Modifier.pinchToZoom(
    key: Any?,
    panWithOneFinger: () -> Boolean,
    onStart: () -> Unit,
    onTransform: (centroid: Offset, pan: Offset, zoom: Float) -> Unit,
    onEnd: () -> Unit,
): Modifier = pointerInput(key) {
    val touchSlop = viewConfiguration.touchSlop
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var active = false
        // One finger only starts panning once it has moved past the touch slop, so taps still count as taps.
        var oneFingerTravel = Offset.Zero
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val pressed = event.changes.count { it.pressed }
            val pan = event.calculatePan()
            val oneFingerPan = pressed == 1 && panWithOneFinger() &&
                (active || (oneFingerTravel + pan).also { oneFingerTravel = it }.getDistance() > touchSlop)
            if ((pressed >= 2 || oneFingerPan) && !event.changes.any { it.isConsumed }) {
                if (!active) {
                    active = true
                    onStart()
                }
                val zoom = if (pressed >= 2) event.calculateZoom() else 1f
                onTransform(event.calculateCentroid(useCurrent = true), pan, zoom)
                event.changes.forEach { if (it.positionChanged()) it.consume() }
            }
        } while (event.changes.any { it.pressed })
        if (active) onEnd()
    }
}
