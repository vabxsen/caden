package com.vabxsen.caden.viewer.pdf

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Point
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.pdf.LoadParams
import android.graphics.pdf.PdfRenderer
import android.graphics.pdf.PdfRendererPreV
import android.graphics.pdf.RenderParams
import android.graphics.pdf.content.PdfPageGotoLinkContent
import android.graphics.pdf.content.PdfPageLinkContent
import android.graphics.pdf.content.PdfPageTextContent
import android.graphics.pdf.models.selection.PageSelection
import android.graphics.pdf.models.selection.SelectionBoundary
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.ext.SdkExtensions
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.RequiresApi
import androidx.annotation.RequiresExtension

/** Text picked out on a page: what it says and its boxes (one per line), in page points. */
internal class SelectedText(val text: String, val boxes: List<RectF>)

/**
 * An open page: its size in PDF points, rendering, and (where the device has Android's newer PDF APIs) its text,
 * links, selection and search. Without those APIs the text calls give nothing.
 */
internal interface BackendPage : AutoCloseable {
    val width: Int
    val height: Int

    /** Draws the page into [bitmap] through [matrix] (page points to bitmap pixels). */
    fun render(bitmap: Bitmap, matrix: Matrix)

    /** Each match's boxes, in page points; empty if the page has no text layer or this device can't search. */
    fun search(query: String): List<List<RectF>>

    /** The page's text in reading order; empty without a text layer. */
    fun text(): String = ""

    /** Links: jumps inside the document and web or email addresses, with their boxes in page points. */
    fun links(): List<PdfLink> = emptyList()

    /**
     * The text from [start] to [end] (page points). The same point twice selects the word there. Null where
     * there is no text.
     */
    fun select(start: PointF, end: PointF): SelectedText? = null

    override fun close()
}

/** One of Android's PDF renderers, all reached through the same small surface. */
internal interface PdfBackend : AutoCloseable {
    val pageCount: Int

    /** True where Android offers text search for PDFs. */
    val canSearch: Boolean

    /** True where the document can be written out again ([writeUnlocked]): the same newer APIs. */
    val canWrite: Boolean get() = false

    fun openPage(index: Int): BackendPage

    /** Writes the open document to [destination] without its password (for printing a locked PDF). */
    fun writeUnlocked(destination: ParcelFileDescriptor): Unit = throw UnsupportedOperationException()

    override fun close()
}

internal object PdfBackends {

    /**
     * Android's newer PDF APIs (passwords, text search): built into Android 15 and later, and in
     * `PdfRendererPreV` on Android 11 to 14 once Google Play system updates bring SDK extension S 13.
     */
    val hasNewApis: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM || hasPreV

    @get:ChecksSdkIntAtLeast(api = 13, extension = Build.VERSION_CODES.S)
    private val hasPreV: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= PRE_V_EXTENSION

    /**
     * Opens [descriptor], which the backend then owns (closing it on [PdfBackend.close]).
     * Throws `SecurityException` if the PDF needs a password (or [password] is wrong), and `IOException`
     * or `IllegalArgumentException` if it isn't a readable PDF.
     */
    fun open(descriptor: ParcelFileDescriptor, password: String?): PdfBackend = when {
        // Android 15 always has extension S 13 (its text and link classes come from it); the check says so to lint.
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM &&
            SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= PRE_V_EXTENSION ->
            ModernBackend.open(descriptor, password)
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= PRE_V_EXTENSION ->
            PreVBackend.open(descriptor, password)
        else -> ClassicBackend(PdfRenderer(descriptor))
    }

    private const val PRE_V_EXTENSION = 13
}

/** Android 8 to 14 without the newer APIs: rendering only. */
private class ClassicBackend(private val renderer: PdfRenderer) : PdfBackend {
    override val pageCount: Int get() = renderer.pageCount
    override val canSearch: Boolean get() = false

    override fun openPage(index: Int): BackendPage {
        val page = renderer.openPage(index)
        return object : BackendPage {
            override val width: Int get() = page.width
            override val height: Int get() = page.height
            override fun render(bitmap: Bitmap, matrix: Matrix) =
                page.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            override fun search(query: String): List<List<RectF>> = emptyList()
            override fun close() = page.close()
        }
    }

    override fun close() = renderer.close()
}

/** Android 15 and later: `PdfRenderer` with passwords and search. */
@RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
@RequiresExtension(extension = Build.VERSION_CODES.S, version = 13)
private class ModernBackend(private val renderer: PdfRenderer) : PdfBackend {
    override val pageCount: Int get() = renderer.pageCount
    override val canSearch: Boolean get() = true
    override val canWrite: Boolean get() = true

    override fun writeUnlocked(destination: ParcelFileDescriptor) = renderer.write(destination, true)

    override fun openPage(index: Int): BackendPage {
        val page = renderer.openPage(index)
        return object : BackendPage {
            override val width: Int get() = page.width
            override val height: Int get() = page.height
            override fun render(bitmap: Bitmap, matrix: Matrix) =
                page.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            override fun search(query: String): List<List<RectF>> = page.searchText(query).map { it.bounds }
            override fun text(): String = joinText(page.textContents)
            override fun links(): List<PdfLink> = toLinks(page.gotoLinks, page.linkContents)
            override fun select(start: PointF, end: PointF): SelectedText? =
                toSelected(page.selectContent(boundary(start), boundary(end)))
            override fun close() = page.close()
        }
    }

    override fun close() = renderer.close()

    companion object {
        fun open(descriptor: ParcelFileDescriptor, password: String?): ModernBackend = ModernBackend(
            if (password == null) {
                PdfRenderer(descriptor)
            } else {
                PdfRenderer(descriptor, LoadParams.Builder().setPassword(password).build())
            },
        )
    }
}

/** Android 11 to 14 with SDK extension S 13: `PdfRendererPreV`, the same features as [ModernBackend]. */
@RequiresApi(Build.VERSION_CODES.R)
@RequiresExtension(extension = Build.VERSION_CODES.S, version = 13)
private class PreVBackend(private val renderer: PdfRendererPreV) : PdfBackend {
    override val pageCount: Int get() = renderer.pageCount
    override val canSearch: Boolean get() = true
    override val canWrite: Boolean get() = true

    override fun writeUnlocked(destination: ParcelFileDescriptor) = renderer.write(destination, true)

    override fun openPage(index: Int): BackendPage {
        val page = renderer.openPage(index)
        return object : BackendPage {
            override val width: Int get() = page.width
            override val height: Int get() = page.height
            override fun render(bitmap: Bitmap, matrix: Matrix) =
                page.render(bitmap, null, matrix, RenderParams.Builder(RenderParams.RENDER_MODE_FOR_DISPLAY).build())
            override fun search(query: String): List<List<RectF>> = page.searchText(query).map { it.bounds }
            override fun text(): String = joinText(page.textContents)
            override fun links(): List<PdfLink> = toLinks(page.gotoLinks, page.linkContents)
            override fun select(start: PointF, end: PointF): SelectedText? =
                toSelected(page.selectContent(boundary(start), boundary(end)))
            override fun close() = page.close()
        }
    }

    override fun close() = renderer.close()

    companion object {
        fun open(descriptor: ParcelFileDescriptor, password: String?): PreVBackend = PreVBackend(
            if (password == null) {
                PdfRendererPreV(descriptor)
            } else {
                PdfRendererPreV(descriptor, LoadParams.Builder().setPassword(password).build())
            },
        )
    }
}

// Shared by the two backends with the newer APIs; the classes they use exist from API 35, or with extension S 13.

@RequiresApi(Build.VERSION_CODES.R)
@RequiresExtension(extension = Build.VERSION_CODES.S, version = 13)
private fun joinText(contents: List<PdfPageTextContent>): String =
    contents.joinToString("\n") { it.text }.trim()

@RequiresApi(Build.VERSION_CODES.R)
@RequiresExtension(extension = Build.VERSION_CODES.S, version = 13)
private fun toLinks(gotos: List<PdfPageGotoLinkContent>, addresses: List<PdfPageLinkContent>): List<PdfLink> {
    val links = ArrayList<PdfLink>(gotos.size + addresses.size)
    gotos.forEach { link ->
        val destination = link.destination
        // Only the page: Caden's own reader gives the spot on it for the links it reads.
        links += PdfLink(link.bounds, PdfLinkTarget.Page(destination.pageNumber, null))
    }
    addresses.forEach { link -> links += PdfLink(link.bounds, PdfLinkTarget.Address(link.uri)) }
    return links
}

@RequiresApi(Build.VERSION_CODES.R)
@RequiresExtension(extension = Build.VERSION_CODES.S, version = 13)
private fun boundary(point: PointF) = SelectionBoundary(Point(point.x.toInt(), point.y.toInt()))

@RequiresApi(Build.VERSION_CODES.R)
@RequiresExtension(extension = Build.VERSION_CODES.S, version = 13)
private fun toSelected(selection: PageSelection?): SelectedText? {
    val contents = selection?.selectedTextContents ?: return null
    val text = contents.joinToString("\n") { it.text }
    val boxes = contents.flatMap { it.bounds }.filter { it.width() > 0f && it.height() > 0f }
    return if (text.isBlank() || boxes.isEmpty()) null else SelectedText(text, boxes)
}
