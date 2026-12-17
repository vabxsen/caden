package com.vabxsen.caden.viewer.pdf

import android.graphics.RectF
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.drawscope.DrawScope

/** One search match: its page and its boxes (one per line it spans), in page points. */
@Immutable
data class PdfMatch(val page: Int, val boxes: List<RectF>)

/** Every match in the document, in reading order, with the matches on each page. */
@Immutable
class PdfMatches(val matches: List<PdfMatch>) {
    /** Indices into [matches] for each page that has any. */
    val byPage: Map<Int, List<Int>> = matches.indices.groupBy { matches[it].page }
}

/** Where the viewer should move to: a page (slider, thumbnails, Jump to page), a link's spot or a search match. */
sealed interface PdfJump {
    data class ToPage(val page: Int) : PdfJump

    /** [y] points down page [page] (a link's or outline entry's destination); null for its top. */
    data class ToPlace(val page: Int, val y: Float?) : PdfJump

    data class ToMatch(val match: PdfMatch) : PdfJump
}

/** Search boxes to draw on one page; [current] gets the stronger orange. */
@Immutable
class PageHighlights(val others: List<RectF>, val current: List<RectF>)

/** The highlights for page [page], or null if it has no matches. */
internal fun PdfMatches?.highlightsFor(page: Int, currentMatch: Int): PageHighlights? {
    val indices = this?.byPage?.get(page) ?: return null
    val others = mutableListOf<RectF>()
    val current = mutableListOf<RectF>()
    indices.forEach { index -> (if (index == currentMatch) current else others) += matches[index].boxes }
    return PageHighlights(others, current)
}

/** Draws [highlights] on a page drawn [pageWidthPoints] points wide into this scope's width. */
internal fun DrawScope.drawHighlights(highlights: PageHighlights, pageWidthPoints: Int, hit: Color, current: Color) {
    if (pageWidthPoints <= 0) return
    val scale = size.width / pageWidthPoints
    fun drawBox(box: RectF, color: Color) = drawRect(
        color = color,
        topLeft = Offset(box.left * scale, box.top * scale),
        size = Size(box.width() * scale, box.height() * scale),
    )
    highlights.others.forEach { drawBox(it, hit) }
    highlights.current.forEach { drawBox(it, current) }
}

/**
 * Dark page mode: a colour matrix that inverts each channel, mapping white paper to [paper] and black text
 * to [ink] (Caden's background and text colours). Photos are inverted too.
 */
fun darkPageFilter(paper: Color, ink: Color): ColorFilter = ColorFilter.colorMatrix(ColorMatrix(darkPageMatrix(paper, ink)))

/** The 4 × 5 matrix behind [darkPageFilter]: per channel, out = (paper − ink) × in + ink × 255. */
internal fun darkPageMatrix(paper: Color, ink: Color): FloatArray {
    fun row(channel: Int, paperValue: Float, inkValue: Float): FloatArray = FloatArray(5).also {
        it[channel] = paperValue - inkValue
        it[4] = inkValue * 255f
    }
    val r = row(0, paper.red, ink.red)
    val g = row(1, paper.green, ink.green)
    val b = row(2, paper.blue, ink.blue)
    val a = floatArrayOf(0f, 0f, 0f, 1f, 0f)
    return r + g + b + a
}
