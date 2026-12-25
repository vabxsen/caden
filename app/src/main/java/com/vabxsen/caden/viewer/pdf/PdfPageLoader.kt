package com.vabxsen.caden.viewer.pdf

import android.graphics.Bitmap
import android.graphics.PointF
import android.graphics.RectF
import android.util.LruCache
import androidx.core.net.toUri
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.setValue
import com.vabxsen.caden.data.files.pdf.PdfLinkDestination
import com.vabxsen.caden.data.files.pdf.PdfNavigation
import com.vabxsen.caden.data.files.pdf.PdfPageLink
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
 * - Thumbnails have their own, smaller cache, so the thumbnails sheet never pushes out the pages.
 * - Once the visible pages are drawn, their links are read (for taps) and, while a screen reader or other
 *   accessibility service is on, their text (for [text]). In a PDF with a form, their fields too ([fields]).
 * - Filling in a form changes how pages look: [invalidate] moves on to a new [generation], and pages are drawn
 *   again (the old bitmap stays on screen until the new one is ready).
 *
 * Main-thread API except for the caches, which are thread-safe.
 */
@Stable
class PdfPageLoader(val document: PdfDocumentRenderer) {

    private val cache = object : LruCache<PageKey, Bitmap>(cacheBytes(PAGE_CACHE_FRACTION)) {
        override fun sizeOf(key: PageKey, value: Bitmap): Int = value.allocationByteCount
    }

    private val thumbnails = object : LruCache<PageKey, Bitmap>(cacheBytes(THUMBNAIL_CACHE_FRACTION)) {
        override fun sizeOf(key: PageKey, value: Bitmap): Int = value.allocationByteCount
    }

    /** Bitmaps for the pages on screen. Compose reads this, so a finished render shows at once. */
    private val shown = mutableStateMapOf<Int, Bitmap>()

    /** The [generation] each bitmap in [shown] was drawn in. */
    private val shownGeneration = HashMap<Int, Int>()

    /** Goes up when the document changes (a form field filled in); bitmaps from before are drawn again. */
    var generation by mutableIntStateOf(0)
        private set

    /** Pages whose render threw; they keep their placeholder instead of retrying forever. */
    private val failed = mutableSetOf<Int>()

    private val linkCache = LruCache<Int, List<PdfLink>>(TEXT_CACHE_PAGES)
    private val textCache = LruCache<Int, String>(TEXT_CACHE_PAGES)

    /** The text of the pages on screen, while it is wanted. Compose reads this (screen reader text). */
    private val shownText = mutableStateMapOf<Int, String>()

    private val fieldCache = LruCache<Int, List<PdfFormField>>(TEXT_CACHE_PAGES)

    /** The form fields of the pages on screen, in a PDF with a form. Compose reads this (fields are tinted). */
    private val shownFields = mutableStateMapOf<Int, List<PdfFormField>>()

    val pageCount: Int get() = document.pageCount

    /** A page has been drawn and is on show. Compose reads this. */
    val anyShown: Boolean get() = shown.isNotEmpty()

    /**
     * Best bitmap for page [index] at [widthPx]: the on-screen one (possibly another size, scaled until
     * the sharper one is ready), else a prefetched one from the cache. Null means "show a placeholder".
     */
    fun bitmap(index: Int, widthPx: Int): Bitmap? = shown[index] ?: cache.get(PageKey(index, widthPx, generation))

    /** Page [index]'s text once read (only while [renderWindow] is asked for text), else null. */
    fun text(index: Int): String? = shownText[index]

    /** Page [index]'s form fields once read (while it is on screen), else none. */
    fun fields(index: Int): List<PdfFormField> = shownFields[index].orEmpty()

    /** The fillable field under [point] (page points) on page [index], allowing [slop] points around each. */
    suspend fun fieldAt(index: Int, point: PointF, slop: Float): PdfFormField? {
        if (!document.canFillForms) return null
        return formFields(index)
            .filter { it.fillable }
            .mapNotNull { field ->
                val distance = distanceTo(field.bounds, point)
                if (distance <= slop) field to distance else null
            }
            .minByOrNull { it.second }?.first
    }

    /**
     * The document changed (a form field was filled in): draws pages again and reads their fields again. Old
     * bitmaps stay on screen until the new ones are ready.
     */
    fun invalidate() {
        generation++
        fieldCache.evictAll()
        cache.evictAll()
        thumbnails.evictAll()
    }

    private suspend fun formFields(index: Int): List<PdfFormField> {
        fieldCache.get(index)?.let { return it }
        return document.formFields(index).also { fieldCache.put(index, it) }
    }

    /**
     * Caden's own reader of the file's outline and link annotations, once the view model has opened it (null until
     * then, or if the file is too large or damaged for it).
     */
    @Volatile
    var navigation: PdfNavigation? = null
        set(value) {
            field = value
            // Links read before it arrived lack the annotations.
            linkCache.evictAll()
        }

    /**
     * Page [index]'s links, read once and kept for a while: the file's link annotations (Caden's reader, every
     * Android version), plus what Android's own link API finds that they don't cover (web addresses written in the
     * text, links Caden's reader couldn't parse).
     */
    suspend fun links(index: Int): List<PdfLink> {
        linkCache.get(index)?.let { return it }
        val annotated = navigation?.let { reader ->
            withContext(Dispatchers.IO) { reader.links(index) }.map { it.toPdfLink() }
        }.orEmpty()
        val found = if (document.hasTextLayer) document.links(index) else emptyList()
        val extra = found.filter { link -> annotated.none { it.overlaps(link) } }
        return (annotated + extra).also { linkCache.put(index, it) }
    }

    /** The link under [point] (page points) on page [index], allowing [slop] points around each box. */
    suspend fun linkAt(index: Int, point: PointF, slop: Float): PdfLink? {
        val links = links(index)
        if (links.isEmpty()) return null
        // The nearest box wins when the slop makes two overlap.
        return links.mapNotNull { link ->
            val distance = link.bounds.minOf { box -> distanceTo(box, point) }
            if (distance <= slop) link to distance else null
        }.minByOrNull { it.second }?.first
    }

    /**
     * Renders [visible] pages, then prefetches around them. [widthFor] gives each page's bitmap width in
     * pixels: the width on screen times the zoom (pages can differ in horizontal mode).
     */
    suspend fun renderWindow(visible: IntRange, center: Int, withText: Boolean = false, widthFor: (Int) -> Int) {
        if (visible.isEmpty()) return
        val lastPage = pageCount - 1
        val onScreen = visible.filter { it in 0..lastPage }.sortedBy { abs(it - center) }

        // Forget pages that left the screen; the cache still has them if there was room.
        shown.keys.filter { it !in onScreen }.forEach {
            shown.remove(it)
            shownGeneration.remove(it)
        }

        for (index in onScreen) {
            val widthPx = widthFor(index)
            if (widthPx <= 0) continue
            val drawnIn = generation
            val bitmap = sharpBitmap(index, widthPx) ?: continue
            if (shown[index] !== bitmap) shown[index] = bitmap
            shownGeneration[index] = drawnIn
        }

        shownFields.keys.filter { it !in onScreen }.forEach { shownFields.remove(it) }
        if (document.canFillForms) {
            for (index in onScreen) {
                val fields = formFields(index)
                if (shownFields[index] != fields) shownFields[index] = fields
            }
        }

        // Links and text are quick next to drawing, so they come right after the visible pages.
        shownText.keys.filter { !withText || it !in onScreen }.forEach { shownText.remove(it) }
        if (document.hasTextLayer) {
            for (index in onScreen) {
                links(index)
                if (withText) {
                    val text = textCache.get(index) ?: document.text(index).also { textCache.put(index, it) }
                    if (shownText[index] != text) shownText[index] = text
                }
            }
        }

        val ahead = listOf(visible.last + 1, visible.last + 2, visible.first - 1).filter { it in 0..lastPage }
        for (index in ahead) {
            val widthPx = widthFor(index)
            if (widthPx <= 0) continue
            // Skip prefetching pages too big to stay in the cache (zoomed in, or landscape on a small heap).
            val (w, h) = document.bitmapSize(index, widthPx)
            if (w.toLong() * h * BYTES_PER_PIXEL > cache.maxSize() / 3) break
            if (cache.get(PageKey(index, widthPx, generation)) == null) renderPage(index, widthPx)
        }
    }

    /** A small render of page [index], [widthPx] wide, for the thumbnails sheet. */
    suspend fun thumbnail(index: Int, widthPx: Int): Bitmap? {
        if (widthPx <= 0 || index in failed) return null
        val key = PageKey(index, widthPx, generation)
        thumbnails.get(key)?.let { return it }
        return try {
            document.render(index, widthPx) { bitmap -> thumbnails.put(key, bitmap) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: OutOfMemoryError) {
            thumbnails.evictAll()
            null
        } catch (_: RuntimeException) {
            null
        }
    }

    /** A bitmap of page [index] at [widthPx], from screen, cache or a fresh render. */
    private suspend fun sharpBitmap(index: Int, widthPx: Int): Bitmap? {
        val (targetWidth, _) = document.bitmapSize(index, widthPx)
        shown[index]?.takeIf { it.width == targetWidth && shownGeneration[index] == generation }?.let { return it }
        cache.get(PageKey(index, widthPx, generation))?.let { return it }
        return renderPage(index, widthPx)
    }

    private suspend fun renderPage(index: Int, widthPx: Int): Bitmap? {
        if (index in failed) return null
        val key = PageKey(index, widthPx, generation)
        return try {
            document.render(index, widthPx) { bitmap -> cache.put(key, bitmap) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: OutOfMemoryError) {
            // Free what we can; the page keeps its placeholder until the next pass.
            cache.evictAll()
            thumbnails.evictAll()
            null
        } catch (_: RuntimeException) {
            failed += index
            null
        }
    }

    /** Drops cached bitmaps and closes the document. */
    fun close() {
        shown.clear()
        shownGeneration.clear()
        shownText.clear()
        shownFields.clear()
        fieldCache.evictAll()
        linkCache.evictAll()
        textCache.evictAll()
        cache.evictAll()
        thumbnails.evictAll()
        document.close()
    }

    private data class PageKey(val index: Int, val widthPx: Int, val generation: Int)

    private companion object {
        const val BYTES_PER_PIXEL = 4
        const val PAGE_CACHE_FRACTION = 8
        const val THUMBNAIL_CACHE_FRACTION = 32

        /** Pages whose links and text are kept. */
        const val TEXT_CACHE_PAGES = 32

        fun PdfPageLink.toPdfLink(): PdfLink = PdfLink(
            bounds = boxes.map { RectF(it.left, it.top, it.right, it.bottom) },
            target = when (val destination = destination) {
                is PdfLinkDestination.Page -> PdfLinkTarget.Page(destination.page, destination.y)
                is PdfLinkDestination.Address -> PdfLinkTarget.Address(destination.uri.toUri())
            },
        )

        fun PdfLink.overlaps(other: PdfLink): Boolean =
            bounds.any { box -> other.bounds.any { RectF.intersects(box, it) } }

        /** 1/[fraction] of the app's max heap. */
        fun cacheBytes(fraction: Int): Int =
            (Runtime.getRuntime().maxMemory() / fraction).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }
}
