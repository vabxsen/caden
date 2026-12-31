package com.vabxsen.caden.data.make

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageLayoutTest {

    private fun assertCrop(expected: Crop, actual: Crop) {
        assertEquals(expected.left, actual.left, 1e-5f)
        assertEquals(expected.top, actual.top, 1e-5f)
        assertEquals(expected.right, actual.right, 1e-5f)
        assertEquals(expected.bottom, actual.bottom, 1e-5f)
    }

    @Test
    fun `an upright picture gets upright paper, a wide one sideways paper`() {
        val tall = PageLayout.of(PixelSize(3000, 4000))
        assertEquals(595 to 842, tall.pageWidth to tall.pageHeight)
        val wide = PageLayout.of(PixelSize(4000, 3000))
        assertEquals(842 to 595, wide.pageWidth to wide.pageHeight)
        val square = PageLayout.of(PixelSize(100, 100))
        assertEquals(595 to 842, square.pageWidth to square.pageHeight)
    }

    @Test
    fun `the picture fits, centred and not stretched, whatever its shape`() {
        for (size in listOf(PixelSize(3000, 4000), PixelSize(4000, 3000), PixelSize(1, 5000), PixelSize(5000, 1), PixelSize(9, 9))) {
            val layout = PageLayout.of(size)
            assertEquals(size.width.toFloat() / size.height, layout.width / layout.height, size.width.toFloat() / size.height * 1e-4f)
            assertTrue(layout.width <= layout.pageWidth + 0.01f && layout.height <= layout.pageHeight + 0.01f)
            assertTrue(layout.width >= layout.pageWidth - 0.01f || layout.height >= layout.pageHeight - 0.01f)
            assertEquals(layout.pageWidth / 2f, layout.x + layout.width / 2, 0.01f)
            assertEquals(layout.pageHeight / 2f, layout.y + layout.height / 2, 0.01f)
        }
    }

    @Test
    fun `turning a crop moves it with the picture, and turning back restores it`() {
        // The top-left corner of a picture is at the top right after a clockwise quarter.
        val topLeft = Crop(0f, 0f, 0.25f, 0.5f)
        assertCrop(Crop(0.5f, 0f, 1f, 0.25f), topLeft.turned(1))
        for (turns in 0..3) assertCrop(topLeft, topLeft.turned(turns).turned(-turns))
        assertCrop(topLeft, topLeft.turned(4))
    }

    @Test
    fun `dragging a corner stops at the edges and at the smallest size`() {
        val corner = Crop.Corner.TOP_LEFT
        assertCrop(Crop(0.2f, 0.3f, 1f, 1f), Crop.Whole.withCorner(corner, 0.2f, 0.3f))
        assertCrop(Crop.Whole, Crop.Whole.withCorner(corner, -5f, -5f))
        assertCrop(Crop(0.9f, 0.9f, 1f, 1f), Crop.Whole.withCorner(corner, 5f, 5f))
        assertCrop(Crop(0f, 0f, 0.1f, 0.1f), Crop.Whole.withCorner(Crop.Corner.BOTTOM_RIGHT, -5f, -5f))
        assertCrop(Crop(0f, 0.2f, 0.7f, 1f), Crop.Whole.withCorner(Crop.Corner.TOP_RIGHT, -0.3f, 0.2f))
    }

    @Test
    fun `moving a crop keeps its size`() {
        val crop = Crop(0.25f, 0.25f, 0.5f, 0.75f)
        assertCrop(Crop(0.75f, 0f, 1f, 0.5f), crop.movedBy(9f, -9f))
        assertCrop(Crop(0.35f, 0.3f, 0.6f, 0.8f), crop.movedBy(0.1f, 0.05f))
    }

    @Test
    fun `a page's size follows its crop and turns, and is never empty`() {
        val page = DraftPage("a", 4000, 3000)
        assertEquals(PixelSize(4000, 3000), page.size)
        assertEquals(PixelSize(3000, 4000), page.turnedOnce().size)
        assertEquals(PixelSize(1500, 1000), page.copy(turns = 1, crop = Crop(0f, 0f, 0.25f, 0.5f)).size)
        assertEquals(page, page.turnedOnce().turnedOnce().turnedOnce().turnedOnce())
        assertEquals(PixelArea(0, 0, 1, 1), DraftPage("b", 1, 1, crop = Crop(0.9f, 0.9f, 1f, 1f)).keptArea())
    }

    @Test
    fun `sizes shrink to fit but never grow`() {
        assertEquals(PixelSize(2400, 1800), PixelSize(4000, 3000).within(2400))
        assertEquals(PixelSize(800, 600), PixelSize(800, 600).within(2400))
        assertEquals(PixelSize(2400, 1), PixelSize(100_000, 3).within(2400))
        assertEquals(1, PixelSize(3600, 2700).sampleFor(2400))
        assertEquals(4, PixelSize(3600, 2700).sampleFor(480))
        assertEquals(1, PixelSize(100, 100).sampleFor(480))
    }

    @Test
    fun `moving a page puts it in its new place`() {
        val pages = listOf("a", "b", "c", "d")
        assertEquals(listOf("b", "c", "a", "d"), pages.moved(0, 2))
        assertEquals(listOf("d", "a", "b", "c"), pages.moved(3, 0))
        assertEquals(pages, pages.moved(1, 1))
        assertEquals(pages, pages.moved(0, 4))
        assertEquals(pages, pages.moved(-1, 2))
    }
}
