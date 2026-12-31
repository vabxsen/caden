package com.vabxsen.caden.data.make

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

/** The part of a picture to keep, as fractions (0 to 1) of its width and height. */
@Serializable
data class Crop(val left: Float = 0f, val top: Float = 0f, val right: Float = 1f, val bottom: Float = 1f) {

    val isWhole: Boolean get() = this == Whole

    /** The same part once the picture has been turned clockwise [quarters] times. */
    fun turned(quarters: Int): Crop {
        var crop = this
        repeat(quarters.mod(4)) { crop = Crop(1f - crop.bottom, crop.left, 1f - crop.top, crop.right) }
        return crop
    }

    /** With [corner] dragged by ([dx], [dy]). It stays inside the picture and at least [MIN_SIZE] each way. */
    fun withCorner(corner: Corner, dx: Float, dy: Float): Crop = Crop(
        left = if (corner.isLeft) (left + dx).coerceIn(0f, right - MIN_SIZE) else left,
        top = if (corner.isTop) (top + dy).coerceIn(0f, bottom - MIN_SIZE) else top,
        right = if (corner.isLeft) right else (right + dx).coerceIn(left + MIN_SIZE, 1f),
        bottom = if (corner.isTop) bottom else (bottom + dy).coerceIn(top + MIN_SIZE, 1f),
    )

    /** Moved whole by ([dx], [dy]), as far as the picture's edges. */
    fun movedBy(dx: Float, dy: Float): Crop {
        val x = dx.coerceIn(-left, 1f - right)
        val y = dy.coerceIn(-top, 1f - bottom)
        return Crop(left + x, top + y, right + x, bottom + y)
    }

    enum class Corner(val isLeft: Boolean, val isTop: Boolean) {
        TOP_LEFT(true, true),
        TOP_RIGHT(false, true),
        BOTTOM_LEFT(true, false),
        BOTTOM_RIGHT(false, false),
    }

    companion object {
        val Whole = Crop()
        const val MIN_SIZE = 0.1f
    }
}

/** A size or an area in whole pixels. */
data class PixelSize(val width: Int, val height: Int)
data class PixelArea(val left: Int, val top: Int, val width: Int, val height: Int)

/**
 * One page of a PDF being made: the picture [file] in the draft's folder ([width] × [height], the right way up), and
 * what the user did to it. The file itself never changes; [turns] (clockwise quarters) and [crop] (of the picture
 * before turning) are applied when the page is drawn or saved.
 */
@Serializable
data class DraftPage(
    val file: String,
    val width: Int,
    val height: Int,
    val turns: Int = 0,
    val crop: Crop = Crop.Whole,
) {
    /** What [crop] keeps, in the file's pixels: never empty, never outside. */
    fun keptArea(): PixelArea {
        val left = (crop.left * width).roundToInt().coerceIn(0, width - 1)
        val top = (crop.top * height).roundToInt().coerceIn(0, height - 1)
        val right = (crop.right * width).roundToInt().coerceIn(left + 1, width)
        val bottom = (crop.bottom * height).roundToInt().coerceIn(top + 1, height)
        return PixelArea(left, top, right - left, bottom - top)
    }

    /** The picture's size on the page: cropped, then turned. */
    val size: PixelSize
        get() {
            val kept = keptArea()
            return if (turns % 2 == 0) PixelSize(kept.width, kept.height) else PixelSize(kept.height, kept.width)
        }

    fun turnedOnce(): DraftPage = copy(turns = (turns + 1) % 4)
}

/** Where a picture goes on its sheet of paper, in points (1/72 inch), from the bottom-left as PDF counts. */
data class PageLayout(
    val pageWidth: Int,
    val pageHeight: Int,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
) {
    companion object {
        const val A4_SHORT = 595
        const val A4_LONG = 842

        /** A4, sideways for a wide picture; the picture as large as fits, in the middle, never stretched. */
        fun of(picture: PixelSize): PageLayout {
            val sideways = picture.width > picture.height
            val pageWidth = if (sideways) A4_LONG else A4_SHORT
            val pageHeight = if (sideways) A4_SHORT else A4_LONG
            val scale = min(pageWidth.toFloat() / picture.width, pageHeight.toFloat() / picture.height)
            val width = picture.width * scale
            val height = picture.height * scale
            return PageLayout(pageWidth, pageHeight, (pageWidth - width) / 2, (pageHeight - height) / 2, width, height)
        }
    }
}

/** This size made to fit in [longest] pixels each way, keeping its shape. Never made larger. */
fun PixelSize.within(longest: Int): PixelSize {
    val side = max(width, height)
    if (side <= longest) return this
    val scale = longest.toFloat() / side
    return PixelSize((width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1))
}

/** The largest power of two this can be shrunk by while its long side stays at least [longest]. */
fun PixelSize.sampleFor(longest: Int): Int {
    var sample = 1
    while (max(width, height) / (sample * 2) >= longest) sample *= 2
    return sample
}

/** This list with the item at [from] moved to [to]; unchanged if either isn't in the list. */
fun <T> List<T>.moved(from: Int, to: Int): List<T> {
    if (from == to || from !in indices || to !in indices) return this
    return toMutableList().apply { add(to, removeAt(from)) }
}
