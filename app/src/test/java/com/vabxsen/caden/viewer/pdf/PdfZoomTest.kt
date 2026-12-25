package com.vabxsen.caden.viewer.pdf

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfZoomTest {

    @Test
    fun `double tap goes to two and a half times, and back to fit`() {
        assertEquals(2.5f, PdfZoomLevels.doubleTapTarget(1f))
        assertEquals(1f, PdfZoomLevels.doubleTapTarget(2.5f))
        assertEquals(1f, PdfZoomLevels.doubleTapTarget(4.2f))
    }

    @Test
    fun `list zoom stays between one and five times`() {
        val state = ListZoomState(initialZoom = 1f, initialPanFraction = 0f)
        state.onViewportWidth(1000)
        state.zoomTo(9f, Offset(500f, 500f), topPadding = 0f)
        assertEquals(5f, state.zoom)
        state.zoomTo(0.2f, Offset(500f, 500f), topPadding = 0f)
        assertEquals(1f, state.zoom)
        assertEquals(0f, state.panX)
    }

    @Test
    fun `list zoom keeps the point under the fingers still`() {
        val state = ListZoomState(initialZoom = 1f, initialPanFraction = 0f)
        state.onViewportWidth(1000)
        val focus = Offset(300f, 700f)
        val scroll = state.zoomTo(2f, focus, topPadding = 100f)
        // Across: the content point under x = 300 at 1× is now drawn at x = 300 again.
        assertEquals(300f, 300f * 2f - state.panX, 0.01f)
        // Down: the list scrolls so the point 600 px below the padding stays put (600 / 1 − 600 / 2).
        assertEquals(300f, scroll, 0.01f)
    }

    @Test
    fun `sideways pan stops at the page edges`() {
        val state = ListZoomState(initialZoom = 2f, initialPanFraction = 0f)
        state.onViewportWidth(1000)
        assertEquals(0f, state.panBy(50f))
        assertEquals(-400f, state.panBy(-400f))
        assertEquals(400f, state.panX)
        state.panBy(-5000f)
        assertEquals(1000f, state.panX)
        assertEquals(1f, state.panFraction)
    }

    @Test
    fun `a panel taking room leaves a zoomed page where it was, and its foot can be reached`() {
        val state = PageZoomState()
        // A page 1.4 times as tall as it is wide, fitted into the room there is.
        val fitted = { room: PageZoomState.Size ->
            val height = minOf(room.height, room.width * 1.4f)
            PageZoomState.Size(height / 1.4f, height)
        }
        val open = PageZoomState.Size(1000f, 2000f)
        state.onRoomChanged(open, middle = 1000f, fitted = fitted)
        state.zoomTo(0, 2f, Offset.Zero, 1000f, 1400f, open)
        state.panBy(Offset(120f, 200f), 1000f, 1400f, open)
        val middleOfPage = 1000f + state.panY

        val less = PageZoomState.Size(1000f, 1200f)
        state.onRoomChanged(less, middle = 800f, fitted = fitted)
        // Same height on screen (2 × 1400) and the page's middle still at the same spot.
        assertEquals(2800f, state.zoom * fitted(less).height, 1f)
        assertEquals(middleOfPage, 800f + state.panY, 1f)
        assertEquals(120f, state.panX, 0.5f)

        // Dragged up as far as it goes, the foot of the page is at the foot of the room, above the panel.
        state.panBy(Offset(0f, -9000f), fitted(less).width, fitted(less).height, less)
        assertEquals(1400f, 800f + state.panY + state.zoom * fitted(less).height / 2f, 1f)
    }

    @Test
    fun `a page at fit stays at fit when the room changes`() {
        val state = PageZoomState()
        val fitted = { room: PageZoomState.Size -> room }
        state.reset(0)
        state.onRoomChanged(PageZoomState.Size(1000f, 2000f), middle = 1000f, fitted = fitted)
        state.onRoomChanged(PageZoomState.Size(1000f, 900f), middle = 600f, fitted = fitted)
        assertEquals(1f, state.zoom)
        assertEquals(0f, state.panY)
    }

    @Test
    fun `a page is drawn in its own shape, unless it is too tall to lay out`() {
        assertEquals(1080 * 842 / 595f, PageSize(595, 842).heightFor(1080), 1f)
        // 10 × 14,400 points: 1,555,200 pixels tall on a phone, which Compose refuses to lay out.
        assertEquals(250_000f, PageSize(10, 14_400).heightFor(1080))
    }

    @Test
    fun `saved sideways position comes back at the new width`() {
        val state = ListZoomState(initialZoom = 3f, initialPanFraction = 0.5f)
        state.onViewportWidth(800)
        assertEquals(800f, state.panX)
    }

    @Test
    fun `a page zoom resets when another page is zoomed`() {
        val state = PageZoomState()
        val viewport = PageZoomState.Size(1000f, 2000f)
        state.zoomTo(3, 2f, Offset.Zero, 1000f, 1400f, viewport)
        assertTrue(state.zoomed)
        assertEquals(3, state.page)
        state.zoomTo(4, 1.5f, Offset.Zero, 1000f, 1400f, viewport)
        assertEquals(4, state.page)
        assertEquals(1.5f, state.zoom)
    }

    @Test
    fun `a page can't be panned past its edges`() {
        val state = PageZoomState()
        val viewport = PageZoomState.Size(1000f, 2000f)
        state.zoomTo(0, 2f, Offset.Zero, 1000f, 1400f, viewport)
        state.panBy(Offset(5000f, 5000f), 1000f, 1400f, viewport)
        // 2000 px wide in a 1000 px view: 500 px each way. 2800 px tall in 2000: 400 px each way.
        assertEquals(500f, state.panX)
        assertEquals(400f, state.panY)
        state.reset(1)
        assertFalse(state.zoomed)
    }
}
