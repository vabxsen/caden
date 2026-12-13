package com.vabxsen.caden.viewer.pdf

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.CancellationException
import kotlin.math.abs

/**
 * Decides which pages to render and keeps the results.
 *
 * - Bitmaps live in an [LruCache] sized at about 1/8 of the app's max heap.
 * - Pages on screen are also held in [shown], which Compose observes; everything else is dropped from
 *   it, so memory stays bounded however long the document is.
 * - [renderWindow] renders the visible pages first (nearest the centre first), then 2 pages ahead and
 *   1 behind. The caller runs it with `collectLatest`, so renders for pages that scroll away are
 *   cancelled.
 *
 * Main-thread API except for the cache, which is thread-safe.
 */
@Stable
class PdfPageLoader(val document: PdfDocumentRenderer) {

    private val cache = object : LruCache<PageKey, Bitmap>(cacheBytes()) {
        override fun sizeOf(key: PageKey, value: Bitmap): Int = value.allocationByteCount
    }

    /** Bitmaps for the pages on screen. Compose reads this, so a finished render shows at once. */
    private val shown = mutableStateMapOf<Int, Bitmap>()

    /** Pages whose render threw; they keep their placeholder instead of retrying forever. */
    private val failed = mutableSetOf<Int>()

    val pageCount: Int get() = document.pageCount

    /**
     * Best bitmap for page [index] at [widthPx]: the on-screen one (possibly an older size, scaled until
     * the sharper one is ready), else a prefetched one from the cache. Null means "show a placeholder".
     */
    fun bitmap(index: Int, widthPx: Int): Bitmap? = shown[index] ?: cache.get(PageKey(index, widthPx))

    /** Renders [visible] pages for a list [widthPx] wide, then prefetches around them. */
    suspend fun renderWindow(visible: IntRange, center: Int, widthPx: Int) {
        if (visible.isEmpty() || widthPx <= 0) return
        val lastPage = pageCount - 1
        val onScreen = visible.filter { it in 0..lastPage }.sortedBy { abs(it - center) }

        // Forget pages that left the screen; the cache still has them if there was room.
        shown.keys.filter { it !in onScreen }.forEach { shown.remove(it) }

        for (index in onScreen) {
            val bitmap = sharpBitmap(index, widthPx) ?: continue
            if (shown[index] !== bitmap) shown[index] = bitmap
        }

        val ahead = listOf(visible.last + 1, visible.last + 2, visible.first - 1).filter { it in 0..lastPage }
        for (index in ahead) {
            // Skip prefetching pages too big to stay in the cache (e.g. landscape on a small heap).
            val (w, h) = document.bitmapSize(index, widthPx)
            if (w.toLong() * h * BYTES_PER_PIXEL > cache.maxSize() / 3) break
            if (cache.get(PageKey(index, widthPx)) == null) renderPage(index, widthPx)
        }
    }

    /** A bitmap of page [index] at the current width, from screen, cache or a fresh render. */
    private suspend fun sharpBitmap(index: Int, widthPx: Int): Bitmap? {
        val (targetWidth, _) = document.bitmapSize(index, widthPx)
        shown[index]?.takeIf { it.width == targetWidth }?.let { return it }
        cache.get(PageKey(index, widthPx))?.let { return it }
        return renderPage(index, widthPx)
    }

    private suspend fun renderPage(index: Int, widthPx: Int): Bitmap? {
        if (index in failed) return null
        return try {
            document.render(index, widthPx) { bitmap -> cache.put(PageKey(index, widthPx), bitmap) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: OutOfMemoryError) {
            // Free what we can; the page keeps its placeholder until the next pass.
            cache.evictAll()
            null
        } catch (_: RuntimeException) {
            failed += index
            null
        }
    }

    /** Drops cached bitmaps and closes the document. */
    fun close() {
        shown.clear()
        cache.evictAll()
        document.close()
    }

    private data class PageKey(val index: Int, val widthPx: Int)

    private companion object {
        const val BYTES_PER_PIXEL = 4

        fun cacheBytes(): Int = (Runtime.getRuntime().maxMemory() / 8).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }
}
