package com.vabxsen.caden.viewer.pdf

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import androidx.compose.runtime.Immutable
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
}

/**
 * Wraps [PdfRenderer], which allows one open page at a time and is not thread-safe: every call runs on
 * one single-threaded dispatcher. Page sizes are read once on open so the list can lay pages out before
 * their bitmaps exist.
 */
class PdfDocumentRenderer private constructor(
    private val renderer: PdfRenderer,
    private val dispatcher: CoroutineDispatcher,
    val pageSizes: List<PageSize>,
    private val tempFile: File?,
) : Closeable {

    @Volatile
    private var closed = false

    val pageCount: Int get() = pageSizes.size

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
                page.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            }
            // Start uploading the texture now, off the frame that first draws it.
            bitmap.prepareToDraw()
            onRendered(bitmap)
            bitmap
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

        private val closeScope = CoroutineScope(SupervisorJob())

        /** Opens [file]. Takes ownership of its descriptor in every case. */
        @OptIn(ExperimentalCoroutinesApi::class)
        suspend fun open(file: SeekableFile): FileResult<PdfDocumentRenderer> {
            val dispatcher = Dispatchers.IO.limitedParallelism(1)
            return withContext(dispatcher) {
                val renderer = try {
                    PdfRenderer(file.descriptor)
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
