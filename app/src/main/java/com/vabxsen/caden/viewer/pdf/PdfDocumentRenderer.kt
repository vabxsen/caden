package com.vabxsen.caden.viewer.pdf

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.PointF
import android.graphics.RectF
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.core.graphics.createBitmap
import com.vabxsen.caden.data.files.FileError
import com.vabxsen.caden.data.files.FileResult
import com.vabxsen.caden.data.files.SeekableFile
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.io.IOException

import kotlin.math.max
import kotlin.math.roundToInt

/** A page's size in PDF points (1/72 inch). */
@Immutable
data class PageSize(val width: Int, val height: Int) {
    /** Width / height, with a sane fallback for broken pages. */
    val aspectRatio: Float
        get() = if (width > 0 && height > 0) width.toFloat() / height else 1f / 1.4142f

    /**
     * How tall the page is drawn when it is [widthPx] pixels wide. Compose can't lay out anything taller than
     * [MAX_LAYOUT_HEIGHT], so a page hundreds of times taller than it is wide is squeezed to that.
     */
    fun heightFor(widthPx: Int): Float = (widthPx / aspectRatio).coerceAtMost(MAX_LAYOUT_HEIGHT)

    private companion object {
        /** A little under Compose's limit (262,142 pixels) for anything up to 8,190 pixels wide. */
        const val MAX_LAYOUT_HEIGHT = 250_000f
    }
}

/** As wide as there is room for, and as tall as [page] is at that width: its own shape, or nearly (see [PageSize.heightFor]). */
internal fun Modifier.pageShape(page: PageSize): Modifier = layout { measurable, constraints ->
    val width = constraints.maxWidth
    val height = constraints.constrainHeight(page.heightFor(width).roundToInt())
    val placeable = measurable.measure(Constraints.fixed(width, height))
    layout(width, height) { placeable.place(0, 0) }
}

/**
 * Wraps Android's PDF renderer, which allows one open page at a time and is not thread-safe: every call
 * runs on one single-threaded dispatcher. Page sizes are read once on open so the list can lay pages out
 * before their bitmaps exist.
 */
class PdfDocumentRenderer private constructor(
    private val renderer: PdfBackend,
    private val dispatcher: CoroutineDispatcher,
    val pageSizes: List<PageSize>,
    private val tempFile: File?,
) : Closeable {

    @Volatile
    private var closed = false

    val pageCount: Int get() = pageSizes.size

    /** True where this device can search the PDF's text (Android's newer PDF APIs). */
    val canSearch: Boolean get() = renderer.canSearch

    /** True where pages have text to select and read aloud (the same newer APIs). */
    val hasTextLayer: Boolean get() = renderer.canSearch

    /** True where a copy without the password can be written, for printing a locked PDF (the same newer APIs). */
    val canWriteUnlocked: Boolean get() = renderer.canWrite

    /** True if the PDF has form fields this device can fill in. */
    val canFillForms: Boolean get() = renderer.hasForms && renderer.canWrite

    /** True where highlights, notes and signatures can be written into a saved copy. */
    val canWriteMarkup: Boolean get() = renderer.canAnnotate && renderer.canWrite

    /** Writes the document to [destination] without its password. False if it couldn't (or is closed). */
    suspend fun writeUnlocked(destination: ParcelFileDescriptor): Boolean = withContext(dispatcher) {
        if (closed || !renderer.canWrite) return@withContext false
        try {
            renderer.write(destination, removePassword = true)
            true
        } catch (_: IOException) {
            false
        } catch (_: RuntimeException) {
            false
        }
    }

    /**
     * "Save a copy": writes the document, with its form entries and [markup] (page index to what goes on it), to
     * [destination]. A locked PDF stays locked. The mark-up is added just for the write and taken off again, so the
     * open document (which Caden draws its own marks over) is as it was. False if it couldn't be written.
     */
    internal suspend fun writeCopy(destination: ParcelFileDescriptor, markup: Map<Int, List<PageMarkup>>): Boolean =
        withContext(dispatcher) {
            val withMarkup = markup.filter { (index, items) -> items.isNotEmpty() && index in 0 until pageCount }
            if (closed || !renderer.canWrite || (withMarkup.isNotEmpty() && !renderer.canAnnotate)) return@withContext false
            val added = ArrayList<Pair<Int, AddedMarkup>>()
            try {
                for ((index, items) in withMarkup) {
                    renderer.openPage(index).use { page -> added += index to page.addMarkup(items) }
                }
                renderer.write(destination, removePassword = false)
                true
            } catch (_: IOException) {
                false
            } catch (_: RuntimeException) {
                false
            } finally {
                for ((index, item) in added.asReversed()) {
                    try {
                        renderer.openPage(index).use { page -> page.removeMarkup(item) }
                    } catch (_: RuntimeException) {
                        // Left on the page: it then shows under Caden's own marks until the file is reopened.
                    }
                }
            }
        }

    /** Page [index]'s form fields, or none (no forms, closed, or a page the library can't read). */
    suspend fun formFields(index: Int): List<PdfFormField> =
        if (!renderer.hasForms) emptyList() else onPage(index, emptyList()) { page -> page.formFields(index) }

    /** Fills in or clicks a form field. False if it didn't take. */
    suspend fun applyFormEdit(edit: PdfFormEdit): Boolean =
        renderer.hasForms && onPage(edit.page, false) { page -> page.applyFormEdit(edit) }

    /**
     * Bitmap size for page [index] rendered [widthPx] wide, capped at [MAX_BITMAP_SIDE] on the long
     * side (above that the UI scales the bitmap instead).
     */
    fun bitmapSize(index: Int, widthPx: Int): Pair<Int, Int> {
        val ratio = pageSizes[index].aspectRatio
        var width = widthPx.coerceAtLeast(1)
        var height = (width / ratio).roundToInt().coerceAtLeast(1)
        val longSide = max(width, height)
        if (longSide > MAX_BITMAP_SIDE) {
            val scale = MAX_BITMAP_SIDE.toFloat() / longSide
            width = (width * scale).roundToInt().coerceAtLeast(1)
            height = (height * scale).roundToInt().coerceAtLeast(1)
        }
        return width to height
    }

    /**
     * Renders page [index] at [widthPx]. [onRendered] runs on the render thread before this returns,
     * so a finished bitmap is kept (cached) even if the caller was cancelled meanwhile.
     * Returns null if the document is closed.
     */
    suspend fun render(index: Int, widthPx: Int, onRendered: (Bitmap) -> Unit): Bitmap? =
        withContext(dispatcher) {
            if (closed) return@withContext null
            ensureActive()
            val (width, height) = bitmapSize(index, widthPx)
            val bitmap = createBitmap(width, height, Bitmap.Config.ARGB_8888)
            // PDF pages are transparent: start from white paper.
            bitmap.eraseColor(Color.WHITE)
            renderer.openPage(index).use { page ->
                val matrix = Matrix().apply {
                    setScale(width / page.width.toFloat(), height / page.height.toFloat())
                }
                page.render(bitmap, matrix)
            }
            // Start uploading the texture now, off the frame that first draws it.
            bitmap.prepareToDraw()
            onRendered(bitmap)
            bitmap
        }

    /**
     * Finds [query] on page [index]: each match's boxes in page points. Empty where this device can't search
     * or once the document is closed.
     */
    suspend fun search(index: Int, query: String): List<List<RectF>> = withContext(dispatcher) {
        if (closed || !renderer.canSearch) return@withContext emptyList()
        ensureActive()
        try {
            renderer.openPage(index).use { page -> page.search(query) }
        } catch (_: RuntimeException) {
            // A broken page has nothing to find; the rest of the document still gets searched.
            emptyList()
        }
    }

    /** Page [index]'s text (at most [MAX_PAGE_TEXT] characters), or empty. */
    suspend fun text(index: Int): String = onPage(index, "") { page ->
        page.text().let { if (it.length > MAX_PAGE_TEXT) it.substring(0, MAX_PAGE_TEXT) else it }
    }

    /** Page [index]'s links, or none. Links to pages that don't exist are left out. */
    suspend fun links(index: Int): List<PdfLink> = onPage(index, emptyList()) { page ->
        page.links().filter { link ->
            val target = link.target
            link.bounds.isNotEmpty() && (target !is PdfLinkTarget.Page || target.page in 0 until pageCount)
        }
    }

    /** The text on page [index] from [start] to [end] (page points); the same point twice picks a word. */
    suspend fun select(index: Int, start: PointF, end: PointF): PdfTextSelection? = onPage(index, null) { page ->
        page.select(start, end)?.let { PdfTextSelection(index, it.text, it.boxes) }
    }

    /** Runs [block] on page [index] on the render thread; [fallback] without a text layer, once closed or on error. */
    private suspend fun <T> onPage(index: Int, fallback: T, block: (BackendPage) -> T): T = withContext(dispatcher) {
        if (closed || !renderer.canSearch || index !in 0 until pageCount) return@withContext fallback
        ensureActive()
        try {
            renderer.openPage(index).use(block)
        } catch (_: RuntimeException) {
            // A page the library can't read has no text; the rest of the document still works.
            fallback
        }
    }

    /** Closes the renderer (and its descriptor) after any render in progress finishes. */
    override fun close() {
        closeScope.launch(dispatcher + NonCancellable) {
            if (closed) return@launch
            closed = true
            renderer.close()
            tempFile?.delete()
        }
    }

    companion object {
        const val MAX_BITMAP_SIDE = 4096

        /** Longer page text is cut (screen readers and memory both suffer past this). */
        const val MAX_PAGE_TEXT = 20_000

        private val closeScope = CoroutineScope(SupervisorJob())

        /**
         * Opens [file], with [password] if given (only on devices with [PdfBackends.hasNewApis]). Takes ownership
         * of its descriptor in every case. A PDF that needs a password, or a wrong password, gives
         * [FileError.PasswordProtected].
         */
        @OptIn(ExperimentalCoroutinesApi::class)
        suspend fun open(file: SeekableFile, password: String? = null): FileResult<PdfDocumentRenderer> {
            val dispatcher = Dispatchers.IO.limitedParallelism(1)
            return withContext(dispatcher) {
                val renderer = try {
                    PdfBackends.open(file.descriptor, password)
                } catch (_: SecurityException) {
                    file.discard()
                    return@withContext FileResult.Failure(FileError.PasswordProtected)
                } catch (_: IOException) {
                    file.discard()
                    return@withContext FileResult.Failure(FileError.Corrupt)
                } catch (_: IllegalArgumentException) {
                    file.discard()
                    return@withContext FileResult.Failure(FileError.Corrupt)
                }
                try {
                    val sizes = List(renderer.pageCount) { index ->
                        renderer.openPage(index).use { page -> PageSize(page.width, page.height) }
                    }
                    if (sizes.isEmpty()) {
                        renderer.close()
                        file.tempFile?.delete()
                        return@withContext FileResult.Failure(FileError.Corrupt)
                    }
                    FileResult.Success(PdfDocumentRenderer(renderer, dispatcher, sizes, file.tempFile))
                } catch (_: RuntimeException) {
                    renderer.close()
                    file.tempFile?.delete()
                    FileResult.Failure(FileError.Corrupt)
                }
            }
        }

        private fun SeekableFile.discard() {
            try {
                descriptor.close()
            } catch (_: IOException) {
                // Nothing more to do.
            }
            tempFile?.delete()
        }
    }
}
