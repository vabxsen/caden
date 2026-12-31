package com.vabxsen.caden.data.make

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import android.util.LruCache
import androidx.core.content.FileProvider
import com.vabxsen.caden.data.files.FileRepository
import com.vabxsen.caden.data.files.FileResult
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/** What became of a picture the user added. */
sealed interface AddResult {
    data class Added(val page: DraftPage) : AddResult

    /** Damaged, not a picture, or no longer there. */
    data object Unreadable : AddResult
    data object StorageFull : AddResult
}

/**
 * PDFs being made from pictures. Each draft is a folder in the cache, holding a tidy copy of every picture added:
 * the right way up, no larger than needed and without the photo's own details (place, date, camera). The user's
 * photos are only read. Nothing here goes into the gallery, and a draft goes away once saved or discarded.
 */
@Singleton
class PdfDraftRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val files: FileRepository,
) {
    /** Lazy: asking for the cache folder touches the disk, and Caden makes this at start-up. */
    private val root by lazy { File(context.cacheDir, FOLDER) }

    /** One full-size picture in memory at a time. */
    private val fullSize = Mutex()

    private val previews = object : LruCache<String, Bitmap>(PREVIEW_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

    /** Starts an empty draft and returns its id. Earlier drafts, left by a closed app, are deleted. */
    suspend fun start(): String = withContext(Dispatchers.IO) {
        root.deleteRecursively()
        previews.evictAll()
        UUID.randomUUID().toString().also { folder(it).mkdirs() }
    }

    suspend fun discard(draft: String) = withContext(Dispatchers.IO) {
        folder(draft).deleteRecursively()
        previews.evictAll()
    }

    /** Deletes drafts nobody has touched for a day: Caden was closed in the middle of one. */
    suspend fun clearOld() = withContext(Dispatchers.IO) {
        val limit = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1)
        root.listFiles()?.filter { it.lastModified() < limit }?.forEach { it.deleteRecursively() }
    }

    /** The pages whose pictures are still there; the system may empty the cache while Caden is closed. */
    suspend fun existing(draft: String, pages: List<DraftPage>): List<DraftPage> = withContext(Dispatchers.IO) {
        pages.filter { File(folder(draft), it.file).isFile }
    }

    /** Adds the photo at [uri]. It is copied first, since access to a picked photo can end at any time. */
    suspend fun add(draft: String, uri: Uri): AddResult = withContext(Dispatchers.IO) {
        val raw = File(folder(draft), newName(RAW))
        try {
            val input = when (val opened = files.openStreamBlocking(uri)) {
                is FileResult.Failure -> return@withContext AddResult.Unreadable
                is FileResult.Success -> opened.value
            }
            input.use { source ->
                val output = try {
                    FileOutputStream(raw)
                } catch (_: IOException) {
                    return@withContext AddResult.StorageFull
                }
                output.use { target ->
                    val buffer = ByteArray(COPY_BUFFER_BYTES)
                    while (true) {
                        val read = try {
                            source.read(buffer)
                        } catch (_: IOException) {
                            return@withContext AddResult.Unreadable
                        }
                        if (read < 0) break
                        coroutineContext.ensureActive()
                        try {
                            target.write(buffer, 0, read)
                        } catch (_: IOException) {
                            return@withContext AddResult.StorageFull
                        }
                    }
                }
            }
            tidy(draft, raw)
        } finally {
            raw.delete()
        }
    }

    /** The name of a new, empty picture file for the camera app to fill; see [cameraUri]. */
    fun newCameraFile(): String = newName(RAW)

    /** Where the camera app writes the picture [name]: this one file, through Caden's FileProvider. */
    fun cameraUri(draft: String, name: String): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.files", File(folder(draft), name))

    /** Adds the picture the camera app wrote to [name]. */
    suspend fun addFromCamera(draft: String, name: String): AddResult = withContext(Dispatchers.IO) {
        val raw = File(folder(draft), name)
        try {
            tidy(draft, raw)
        } finally {
            raw.delete()
        }
    }

    suspend fun deleteCameraFile(draft: String, name: String) {
        withContext(Dispatchers.IO) { File(folder(draft), name).delete() }
    }

    /** Turns [raw], a picture as it came, into the draft's own copy of it. */
    private suspend fun tidy(draft: String, raw: File): AddResult = fullSize.withLock {
        val bitmap = PictureDecoder.decode(raw, SOURCE_LONGEST) ?: return AddResult.Unreadable
        val name = newName(JPEG)
        val target = File(folder(draft), name)
        try {
            val saved = FileOutputStream(target).use { bitmap.compress(Bitmap.CompressFormat.JPEG, SOURCE_QUALITY, it) }
            if (!saved) throw IOException("The picture couldn't be written")
            AddResult.Added(DraftPage(name, bitmap.width, bitmap.height))
        } catch (e: IOException) {
            Log.w(TAG, "Couldn't keep a picture", e)
            target.delete()
            AddResult.StorageFull
        } finally {
            bitmap.recycle()
        }
    }

    /** [page] as it will look, about [longest] pixels each way, if it is in memory already. */
    fun cachedPreview(page: DraftPage, longest: Int): Bitmap? = previews.get(previewKey(page, longest))

    /** [page] as it will look, cropped and turned, about [longest] pixels each way. Null if its file is gone. */
    suspend fun preview(draft: String, page: DraftPage, longest: Int): Bitmap? = withContext(Dispatchers.IO) {
        cachedPreview(page, longest) ?: draw(draft, page, longest)?.also { previews.put(previewKey(page, longest), it) }
    }

    /**
     * Writes [pages] as a PDF to [destination], a new file the user just named; [onPage] hears how many pages are
     * done. False if it couldn't be written. A file that couldn't be finished, or was cancelled, is deleted.
     */
    suspend fun write(draft: String, pages: List<DraftPage>, destination: Uri, onPage: (Int) -> Unit): Boolean =
        withContext(Dispatchers.IO) {
            var finished = false
            try {
                val descriptor = when (val opened = files.openForWrite(destination)) {
                    is FileResult.Failure -> return@withContext false
                    is FileResult.Success -> opened.value
                }
                ParcelFileDescriptor.AutoCloseOutputStream(descriptor).buffered(WRITE_BUFFER_BYTES).use { out ->
                    val pdf = ImagePdfWriter(out)
                    pages.forEachIndexed { index, page ->
                        coroutineContext.ensureActive()
                        val jpeg = fullSize.withLock { pageJpeg(draft, page) }
                            ?: throw IOException("A picture is missing")
                        pdf.addPage(jpeg.bytes, jpeg.size, PageLayout.of(page.size))
                        onPage(index + 1)
                    }
                    coroutineContext.ensureActive()
                    pdf.finish()
                }
                finished = true
            } catch (e: IOException) {
                Log.w(TAG, "Couldn't write the PDF", e)
            } catch (e: OutOfMemoryError) {
                Log.w(TAG, "Not enough memory for the PDF", e)
            } finally {
                if (!finished) withContext(NonCancellable) { files.deleteCreated(destination) }
            }
            finished
        }

    private class Jpeg(val bytes: ByteArray, val size: PixelSize)

    private fun pageJpeg(draft: String, page: DraftPage): Jpeg? {
        val bitmap = draw(draft, page, PAGE_LONGEST) ?: return null
        val out = ByteArrayOutputStream(JPEG_START_BYTES)
        bitmap.compress(Bitmap.CompressFormat.JPEG, PAGE_QUALITY, out)
        return Jpeg(out.toByteArray(), PixelSize(bitmap.width, bitmap.height)).also { bitmap.recycle() }
    }

    /** [page] cropped and turned, at most [longest] pixels each way. */
    private fun draw(draft: String, page: DraftPage, longest: Int): Bitmap? {
        val kept = page.keptArea()
        val sample = PixelSize(kept.width, kept.height).sampleFor(longest)
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val source = BitmapFactory.decodeFile(File(folder(draft), page.file).path, options) ?: return null
        // The same area in the picture as it was read, which may be smaller than its file.
        val area = page.copy(width = source.width, height = source.height).keptArea()
        val target = PixelSize(area.width, area.height).within(longest)
        val matrix = Matrix().apply {
            setScale(target.width.toFloat() / area.width, target.height.toFloat() / area.height)
            postRotate(page.turns * 90f)
        }
        val drawn = Bitmap.createBitmap(source, area.left, area.top, area.width, area.height, matrix, true)
        if (drawn !== source) source.recycle()
        return drawn
    }

    private fun previewKey(page: DraftPage, longest: Int) = "$longest|$page"

    private fun folder(draft: String) = File(root, draft)

    private fun newName(extension: String) = UUID.randomUUID().toString() + extension

    companion object {
        private const val TAG = "CadenMakePdf"

        /** Folder in `cacheDir`; also in `res/xml/file_paths.xml`, for the camera. */
        private const val FOLDER = "pdf-draft"
        private const val RAW = ".raw"
        private const val JPEG = ".jpg"

        /** The draft's copies: larger than a page needs, so a cropped part still has detail. */
        private const val SOURCE_LONGEST = 3600
        private const val SOURCE_QUALITY = 92

        /** Pictures in the PDF: about 200 dots per inch on A4, where small print stays readable. */
        private const val PAGE_LONGEST = 2400
        private const val PAGE_QUALITY = 85

        private const val PREVIEW_CACHE_BYTES = 32 * 1024 * 1024
        private const val COPY_BUFFER_BYTES = 64 * 1024
        private const val WRITE_BUFFER_BYTES = 64 * 1024
        private const val JPEG_START_BYTES = 1024 * 1024
    }
}
