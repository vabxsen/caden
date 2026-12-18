package com.vabxsen.caden.viewer.pdf

import com.vabxsen.caden.data.markup.Signature
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** A box in page points (y down), in plain numbers so this geometry can be tested off a device. */
data class PageBox(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
}

/** Where "Save a copy" puts notes and how it draws signatures, in page points. */
object MarkupGeometry {

    /**
     * The size a note's text is meant to come out at. Android writes a note box's text on one line, sized to fill
     * the box (from a fixed set of sizes: 9, 10, 12, ...), so a note is written as one box per line, each just
     * wide enough for its line at this size: wider and the text grows.
     */
    const val NOTE_FONT_POINTS = 10f

    /** How tall each line's box is, and how much one overlaps the one above so their borders make one rule. */
    const val NOTE_LINE_BOX_POINTS = 15f
    const val NOTE_BORDER_POINTS = 1f

    /** Each box is this much wider than its line, so the next size up never fits. */
    private const val NOTE_FIT_SLACK = 1.08f

    /** A note wraps at the passage's width, or this much if the passage is narrower. */
    const val NOTE_MIN_WIDTH_POINTS = 160f

    /** A note keeps this far from the page's edges where it can. */
    const val NOTE_MARGIN_POINTS = 12f

    /** A note sits this far below (or above) its highlight. */
    const val NOTE_GAP_POINTS = 4f

    /** One line of a note and the box it's written in. */
    data class NoteLine(val text: String, val box: PageBox)

    /** Where a note goes: all of it ([box]) and each of its [lines]. */
    data class NoteLayout(val box: PageBox, val lines: List<NoteLine>)

    /**
     * Where a note on a highlight over [passage] goes: its [text] wrapped at the passage's width (at least
     * [NOTE_MIN_WIDTH_POINTS]), one box per line, stacked just below the passage, or above it when there's no room
     * below, and on the page. Blank lines are dropped.
     */
    fun noteLayout(passage: List<PageBox>, text: String, pageWidth: Float, pageHeight: Float): NoteLayout {
        val left0 = passage.minOfOrNull { it.left } ?: NOTE_MARGIN_POINTS
        val right0 = passage.maxOfOrNull { it.right } ?: (left0 + NOTE_MIN_WIDTH_POINTS)
        val top0 = passage.minOfOrNull { it.top } ?: NOTE_MARGIN_POINTS
        val bottom0 = passage.maxOfOrNull { it.bottom } ?: top0

        val usableWidth = max(pageWidth - 2 * NOTE_MARGIN_POINTS, 1f)
        val wrapWidth = (min(max(right0 - left0, NOTE_MIN_WIDTH_POINTS), usableWidth) - 2 * NOTE_BORDER_POINTS) /
            NOTE_FIT_SLACK
        val lines = noteLines(text, max(wrapWidth, NOTE_FONT_POINTS)).filter { it.isNotBlank() }
        val widths = lines.map { min(lineBoxWidth(it), usableWidth) }
        val width = widths.maxOrNull() ?: 0f
        val height = min(noteHeight(lines.size), max(pageHeight - 2 * NOTE_MARGIN_POINTS, 1f))
        val left = left0.coerceIn(NOTE_MARGIN_POINTS, max(pageWidth - NOTE_MARGIN_POINTS - width, NOTE_MARGIN_POINTS))

        val below = bottom0 + NOTE_GAP_POINTS
        val above = top0 - NOTE_GAP_POINTS - height
        val top = when {
            below + height <= pageHeight - NOTE_MARGIN_POINTS -> below
            above >= NOTE_MARGIN_POINTS -> above
            else -> (pageHeight - NOTE_MARGIN_POINTS - height).coerceAtLeast(NOTE_MARGIN_POINTS)
        }
        val pitch = NOTE_LINE_BOX_POINTS - NOTE_BORDER_POINTS
        val boxes = lines.mapIndexed { i, line ->
            val lineTop = top + i * pitch
            NoteLine(line, PageBox(left, lineTop, left + widths[i], lineTop + NOTE_LINE_BOX_POINTS))
        }
        return NoteLayout(PageBox(left, top, left + width, top + height), boxes)
    }

    /** How wide the box for [line] is: the line at [NOTE_FONT_POINTS], a little room, and the borders. */
    fun lineBoxWidth(line: String): Float = textWidth(line, NOTE_FONT_POINTS) * NOTE_FIT_SLACK + 2 * NOTE_BORDER_POINTS

    /** How tall a note of [lines] lines is, its boxes overlapping by a border. */
    fun noteHeight(lines: Int): Float =
        max(lines, 1) * (NOTE_LINE_BOX_POINTS - NOTE_BORDER_POINTS) + NOTE_BORDER_POINTS

    /**
     * [text] broken into lines no wider than [width] points at [NOTE_FONT_POINTS]: at spaces where it can, inside
     * a word only when the word alone is too wide. Its own line breaks are kept.
     */
    fun noteLines(text: String, width: Float): List<String> {
        val lines = ArrayList<String>()
        text.trim().split('\n').forEach { paragraph ->
            var line = StringBuilder()
            paragraph.trim().split(' ').filter { it.isNotEmpty() }.forEach { word ->
                val joined = if (line.isEmpty()) word else "$line $word"
                when {
                    textWidth(joined, NOTE_FONT_POINTS) <= width -> line = StringBuilder(joined)
                    textWidth(word, NOTE_FONT_POINTS) <= width -> {
                        lines += line.toString()
                        line = StringBuilder(word)
                    }
                    else -> {
                        if (line.isNotEmpty()) lines += line.toString()
                        line = StringBuilder()
                        word.forEach { char ->
                            if (line.isNotEmpty() && textWidth("$line$char", NOTE_FONT_POINTS) > width) {
                                lines += line.toString()
                                line = StringBuilder()
                            }
                            line.append(char)
                        }
                    }
                }
            }
            lines += line.toString()
        }
        return lines
    }

    /** How wide [text] is in Helvetica at [size] points, the font Android writes notes in. */
    fun textWidth(text: String, size: Float): Float {
        var units = 0
        text.forEach { char ->
            val code = char.code
            units += if (code in HELVETICA_FIRST until HELVETICA_FIRST + HELVETICA_WIDTHS.size) {
                HELVETICA_WIDTHS[code - HELVETICA_FIRST]
            } else {
                HELVETICA_OTHER
            }
        }
        return units * size / 1000f
    }

    /** Helvetica's advance widths (thousandths of the size) for the characters from space to tilde. */
    private const val HELVETICA_FIRST = 32
    private const val HELVETICA_OTHER = 600
    private val HELVETICA_WIDTHS = intArrayOf(
        278, 278, 355, 556, 556, 889, 667, 191, 333, 333, 389, 584, 278, 333, 278, 278,
        556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 278, 278, 584, 584, 584, 556,
        1015, 667, 667, 722, 722, 667, 611, 778, 722, 278, 500, 667, 556, 833, 722, 778,
        667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 278, 278, 278, 469, 556,
        333, 556, 556, 500, 556, 556, 278, 556, 556, 222, 222, 500, 222, 833, 556, 556,
        556, 556, 333, 500, 278, 556, 500, 722, 500, 500, 500, 334, 260, 334, 584,
    )

    /** Sides on the circles that round each joint and end of a signature stroke. */
    private const val ROUND_SIDES = 10

    /**
     * [signature] drawn into [bounds] as filled shapes: a bar along each piece of each stroke and a round dot at
     * each point, so the pen has round ends and joints. Each shape is a polygon (x, y pairs), all wound the same
     * way, so filled together they make one solid outline. Points closer together than the pen allows to see are
     * dropped first.
     */
    fun inkShapes(signature: Signature, bounds: PageBox): List<FloatArray> {
        val pen = signature.strokeWidth * bounds.height
        if (pen <= 0f || bounds.width <= 0f || bounds.height <= 0f) return emptyList()
        val radius = pen / 2f
        val shapes = ArrayList<FloatArray>()
        signature.strokes.forEach { stroke ->
            val points = ArrayList<Float>(stroke.size)
            var i = 0
            while (i + 1 < stroke.size) {
                points += bounds.left + stroke[i] * bounds.width
                points += bounds.top + stroke[i + 1] * bounds.height
                i += 2
            }
            val kept = simplify(smooth(points), tolerance = pen * SIMPLIFY_FRACTION)
            val count = kept.size / 2
            for (p in 0 until count) shapes += wound(circle(kept[p * 2], kept[p * 2 + 1], radius))
            for (p in 0 until count - 1) {
                bar(kept[p * 2], kept[p * 2 + 1], kept[p * 2 + 2], kept[p * 2 + 3], radius)?.let { shapes += wound(it) }
            }
        }
        return shapes
    }

    /**
     * The curve the screen draws through [points] (x, y pairs): a quadratic from each point's middle to the next's,
     * bent toward the point between, as a run of short lines, [CURVE_STEPS] to a curve.
     */
    internal fun smooth(points: List<Float>): List<Float> {
        val count = points.size / 2
        if (count <= 2) return points
        val out = ArrayList<Float>((count * CURVE_STEPS + 2) * 2)
        var startX = points[0]
        var startY = points[1]
        out += startX
        out += startY
        for (i in 1 until count - 1) {
            val controlX = points[i * 2]
            val controlY = points[i * 2 + 1]
            val endX = (controlX + points[i * 2 + 2]) / 2f
            val endY = (controlY + points[i * 2 + 3]) / 2f
            for (step in 1..CURVE_STEPS) {
                val t = step / CURVE_STEPS.toFloat()
                val u = 1f - t
                out += u * u * startX + 2 * u * t * controlX + t * t * endX
                out += u * u * startY + 2 * u * t * controlY + t * t * endY
            }
            startX = endX
            startY = endY
        }
        out += points[points.size - 2]
        out += points[points.size - 1]
        return out
    }

    private const val CURVE_STEPS = 6

    /** Points that move a stroke less than this much of the pen's width are dropped. */
    private const val SIMPLIFY_FRACTION = 0.15f

    private fun circle(cx: Float, cy: Float, radius: Float): FloatArray = FloatArray(ROUND_SIDES * 2) { i ->
        val angle = 2 * PI * (i / 2) / ROUND_SIDES
        if (i % 2 == 0) cx + radius * cos(angle).toFloat() else cy + radius * sin(angle).toFloat()
    }

    /** The rectangle [radius] either side of the line from (x1, y1) to (x2, y2); null for a zero-length piece. */
    private fun bar(x1: Float, y1: Float, x2: Float, y2: Float, radius: Float): FloatArray? {
        val length = hypot(x2 - x1, y2 - y1)
        if (length <= 0f) return null
        val nx = -(y2 - y1) / length * radius
        val ny = (x2 - x1) / length * radius
        return floatArrayOf(x1 + nx, y1 + ny, x2 + nx, y2 + ny, x2 - nx, y2 - ny, x1 - nx, y1 - ny)
    }

    /** [polygon] wound one way (positive area, y down), reversed if it went the other. */
    internal fun wound(polygon: FloatArray): FloatArray {
        if (signedArea(polygon) >= 0f) return polygon
        val count = polygon.size / 2
        return FloatArray(polygon.size) { i ->
            val point = count - 1 - i / 2
            polygon[point * 2 + i % 2]
        }
    }

    /** The area of [polygon] (x, y pairs) by the shoelace formula: positive one way round, negative the other. */
    internal fun signedArea(polygon: FloatArray): Float {
        val count = polygon.size / 2
        var sum = 0f
        for (i in 0 until count) {
            val j = (i + 1) % count
            sum += polygon[i * 2] * polygon[j * 2 + 1] - polygon[j * 2] * polygon[i * 2 + 1]
        }
        return sum / 2f
    }

    /** Ramer–Douglas–Peucker: the points (x, y pairs) of a line that keep its shape to within [tolerance]. */
    internal fun simplify(points: List<Float>, tolerance: Float): FloatArray {
        val count = points.size / 2
        if (count <= 2 || tolerance <= 0f) return points.toFloatArray()
        val keep = BooleanArray(count)
        keep[0] = true
        keep[count - 1] = true
        val stack = ArrayDeque<Pair<Int, Int>>()
        stack.addLast(0 to count - 1)
        while (stack.isNotEmpty()) {
            val (first, last) = stack.removeLast()
            var farthest = -1
            var distance = 0f
            for (i in first + 1 until last) {
                val d = distanceToLine(points, i, first, last)
                if (d > distance) {
                    distance = d
                    farthest = i
                }
            }
            if (farthest >= 0 && distance > tolerance) {
                keep[farthest] = true
                stack.addLast(first to farthest)
                stack.addLast(farthest to last)
            }
        }
        val kept = ArrayList<Float>()
        for (i in 0 until count) {
            if (!keep[i]) continue
            kept += points[i * 2]
            kept += points[i * 2 + 1]
        }
        return kept.toFloatArray()
    }

    private fun distanceToLine(points: List<Float>, i: Int, a: Int, b: Int): Float {
        val px = points[i * 2]
        val py = points[i * 2 + 1]
        val ax = points[a * 2]
        val ay = points[a * 2 + 1]
        val bx = points[b * 2]
        val by = points[b * 2 + 1]
        val length = hypot(bx - ax, by - ay)
        if (length == 0f) return hypot(px - ax, py - ay)
        return abs((bx - ax) * (ay - py) - (ax - px) * (by - ay)) / length
    }
}
