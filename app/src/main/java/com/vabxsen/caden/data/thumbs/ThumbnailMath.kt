package com.vabxsen.caden.data.thumbs

import java.security.MessageDigest

/** A preview's bitmap size, and the scale that draws the source into it. */
data class ThumbnailSize(val width: Int, val height: Int, val scale: Float)

/** The pure parts of making previews: cache keys and sizes. */
object ThumbnailMath {

    /**
     * The cache key for a file: a hash of its address and size, so a file replaced by a different one (a new
     * size) gets a new preview. Hashed so no address shows up in a file name.
     */
    fun key(uri: String, sizeBytes: Long?): String {
        val digest = MessageDigest.getInstance("SHA-256").digest("v$VERSION|$uri|${sizeBytes ?: -1}".toByteArray())
        return digest.take(KEY_BYTES).joinToString("") { "%02x".format(it) }
    }

    /**
     * The top of a page (or cover) [width] × [height] drawn [targetWidth] wide: as tall as the page, but at most
     * square. A card shows the top of it, cropped to the card's shape. Null for a page with no size.
     */
    fun topOf(width: Int, height: Int, targetWidth: Int): ThumbnailSize? {
        if (width <= 0 || height <= 0 || targetWidth <= 0) return null
        val scale = targetWidth.toFloat() / width
        val scaledHeight = Math.round(height * scale).coerceAtLeast(1)
        return ThumbnailSize(targetWidth, minOf(scaledHeight, targetWidth), scale)
    }

    /**
     * The power-of-two step for decoding an image [width] × [height] at least [targetWidth] wide, but never more
     * than [maxPixels] pixels (a very tall image is decoded smaller rather than filling memory).
     */
    fun sampleSize(width: Int, height: Int, targetWidth: Int, maxPixels: Long): Int {
        if (width <= 0 || height <= 0) return 1
        var sample = 1
        while (width / (sample * 2) >= targetWidth) sample *= 2
        while ((width.toLong() / sample) * (height.toLong() / sample) > maxPixels) sample *= 2
        return sample
    }

    /** Bump when previews are drawn differently, so old ones aren't reused. */
    private const val VERSION = 1
    private const val KEY_BYTES = 16
}
