package com.vabxsen.caden.data.thumbs

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import com.vabxsen.caden.data.files.FileKind
import com.vabxsen.caden.data.files.FileRepository
import com.vabxsen.caden.data.files.FileResult
import com.vabxsen.caden.data.files.ZipArchive
import com.vabxsen.caden.viewer.pdf.PdfBackends
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Previews for the file cards: a PDF's first page, an EPUB's cover. Other types (and any file that can't be
 * read: locked, damaged, gone) have none, and keep their drawn card.
 *
 * Made at most [MAX_AT_ONCE] at a time, off the main thread, then kept twice: in memory (an LRU of about
 * [MEMORY_BYTES]) and on disk in `cacheDir/thumbs` (WebP, keyed by [ThumbnailMath.key], trimmed oldest-first past
 * [MAX_DISK_BYTES]), so a file is drawn once, not every time it scrolls into view.
 */
@Singleton
class ThumbnailRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val files: FileRepository,
) {
    private val dir: File get() = File(context.cacheDir, DIR)

    private val memory = object : LruCache<String, Bitmap>(MEMORY_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

    /** Files that had no preview this session, so they aren't tried again on every scroll. */
    private val failed: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** One lock per file, so two cards showing the same file make its preview once. */
    private val locks = ConcurrentHashMap<String, Mutex>()

    private val permits = Semaphore(MAX_AT_ONCE)

    /** True for the types that get a real preview. */
    fun supports(kind: FileKind): Boolean = kind == FileKind.PDF || kind == FileKind.EPUB

    /** The preview if it is in memory now, so a card scrolled back into view shows it at once. */
    fun cached(uri: String, sizeBytes: Long?): Bitmap? = memory.get(ThumbnailMath.key(uri, sizeBytes))

    /** The preview of [uri], made if need be; null if [kind] has none or the file can't give one. */
    suspend fun thumbnail(uri: String, kind: FileKind, sizeBytes: Long?): Bitmap? {
        if (!supports(kind)) return null
        val key = ThumbnailMath.key(uri, sizeBytes)
        memory.get(key)?.let { return it }
        if (key in failed) return null
        return locks.getOrPut(key) { Mutex() }.withLock {
            memory.get(key) ?: if (key in failed) null else load(key, uri, kind)
        }
    }

    /** Drops [uri]'s preview from memory and disk (the file left the library). */
    suspend fun forget(uri: String, sizeBytes: Long?) = withContext(Dispatchers.IO) {
        val key = ThumbnailMath.key(uri, sizeBytes)
        memory.remove(key)
        failed.remove(key)
        File(dir, key + EXTENSION).delete()
    }

    private suspend fun load(key: String, uri: String, kind: FileKind): Bitmap? = withContext(Dispatchers.IO) {
        val stored = readDisk(key)
        val bitmap = stored ?: permits.withPermit { make(uri, kind) }
        if (bitmap == null) {
            failed += key
        } else {
            // Kept even if the card has gone meanwhile: the work is done, and the card may come back.
            withContext(NonCancellable) {
                if (stored == null) writeDisk(key, bitmap)
                memory.put(key, bitmap)
            }
        }
        bitmap
    }

    private suspend fun make(uri: String, kind: FileKind): Bitmap? = when (kind) {
        FileKind.PDF -> firstPage(uri)
        FileKind.EPUB -> cover(uri)
        else -> null
    }

    // PDF

    private suspend fun firstPage(uri: String): Bitmap? {
        val file = (files.openSeekable(uri.toUri()) as? FileResult.Success)?.value ?: return null
        return try {
            renderFirstPage(file.descriptor)
        } finally {
            file.tempFile?.delete()
        }
    }

    /** Takes [descriptor], which is closed afterwards. A locked or broken PDF gives null. */
    private fun renderFirstPage(descriptor: ParcelFileDescriptor): Bitmap? {
        val pdf = try {
            PdfBackends.open(descriptor, password = null)
        } catch (_: SecurityException) {
            descriptor.closeQuietly()
            return null
        } catch (_: IOException) {
            descriptor.closeQuietly()
            return null
        } catch (_: IllegalArgumentException) {
            descriptor.closeQuietly()
            return null
        }
        return try {
            pdf.use {
                if (pdf.pageCount < 1) return null
                pdf.openPage(0).use { page ->
                    val size = ThumbnailMath.topOf(page.width, page.height, WIDTH_PX) ?: return null
                    val bitmap = createBitmap(size.width, size.height)
                    // PDF pages are transparent: start from white paper.
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, Matrix().apply { setScale(size.scale, size.scale) })
                    bitmap
                }
            }
        } catch (_: RuntimeException) {
            // A page the renderer can't draw.
            null
        }
    }

    // EPUB

    private suspend fun cover(uri: String): Bitmap? {
        val buffer = (files.map(uri.toUri(), MAX_BOOK_BYTES) as? FileResult.Success)?.value ?: return null
        val zip = ZipArchive.read(buffer) ?: return null
        val container = zip.read(EpubCover.CONTAINER_PATH, MAX_XML_BYTES)?.decodeToString() ?: return null
        val packagePath = EpubCover.packagePath(container) ?: return null
        val opf = zip.read(packagePath, MAX_XML_BYTES)?.decodeToString() ?: return null
        val coverPath = EpubCover.coverPath(opf, packagePath) ?: return null
        val image = zip.read(coverPath, MAX_COVER_BYTES) ?: return null
        return decodeCover(image)
    }

    /** Decodes [bytes] small (never the full picture), then draws the top of it [WIDTH_PX] wide on white. */
    private fun decodeCover(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = ThumbnailMath.sampleSize(bounds.outWidth, bounds.outHeight, WIDTH_PX, MAX_DECODE_PIXELS)
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        val size = ThumbnailMath.topOf(decoded.width, decoded.height, WIDTH_PX)
        if (size == null) {
            decoded.recycle()
            return null
        }
        val bitmap = createBitmap(size.width, size.height)
        // Transparent covers sit on white, as on paper.
        bitmap.eraseColor(Color.WHITE)
        Canvas(bitmap).drawBitmap(decoded, Matrix().apply { setScale(size.scale, size.scale) }, FILTER)
        decoded.recycle()
        return bitmap
    }

    // Disk

    private fun readDisk(key: String): Bitmap? {
        val file = File(dir, key + EXTENSION)
        if (!file.isFile) return null
        val bitmap = BitmapFactory.decodeFile(file.path)
        if (bitmap == null) {
            file.delete()
            return null
        }
        // Recently shown previews are the last to be trimmed.
        file.setLastModified(System.currentTimeMillis())
        return bitmap
    }

    private fun writeDisk(key: String, bitmap: Bitmap) {
        val folder = dir
        folder.mkdirs()
        val target = File(folder, key + EXTENSION)
        val part = File(folder, key + PART)
        try {
            val written = part.outputStream().use { bitmap.compress(webp(), QUALITY, it) }
            if (!written || !part.renameTo(target)) part.delete()
        } catch (_: IOException) {
            part.delete()
        }
        trimDisk(folder)
    }

    private fun trimDisk(folder: File) {
        val stored = folder.listFiles { file -> file.name.endsWith(EXTENSION) } ?: return
        var total = stored.sumOf { it.length() }
        if (total <= MAX_DISK_BYTES) return
        for (file in stored.sortedBy { it.lastModified() }) {
            if (total <= TRIM_TO_BYTES) break
            val length = file.length()
            if (file.delete()) total -= length
        }
    }

    private fun webp(): Bitmap.CompressFormat = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Bitmap.CompressFormat.WEBP_LOSSY
    } else {
        @Suppress("DEPRECATION")
        Bitmap.CompressFormat.WEBP
    }

    private fun ParcelFileDescriptor.closeQuietly() {
        try {
            close()
        } catch (_: IOException) {
            // Nothing more to do.
        }
    }

    private companion object {
        const val DIR = "thumbs"
        const val EXTENSION = ".webp"
        const val PART = ".part"
        const val QUALITY = 82

        /** Previews are this wide: about a phone card's width in pixels. A card shows the top of the page. */
        const val WIDTH_PX = 480
        const val MAX_AT_ONCE = 2
        const val MEMORY_BYTES = 16 * 1024 * 1024
        const val MAX_DISK_BYTES = 20L * 1024 * 1024
        const val TRIM_TO_BYTES = 16L * 1024 * 1024

        const val MAX_BOOK_BYTES = 256L * 1024 * 1024
        const val MAX_XML_BYTES = 2 * 1024 * 1024
        const val MAX_COVER_BYTES = 16 * 1024 * 1024
        const val MAX_DECODE_PIXELS = 4_000_000L

        val FILTER = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    }
}
