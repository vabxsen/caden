package com.vabxsen.caden.viewer.pdf

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.pdf.LoadParams
import android.graphics.pdf.PdfRenderer
import android.graphics.pdf.PdfRendererPreV
import android.graphics.pdf.RenderParams
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.ext.SdkExtensions
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.RequiresApi
import androidx.annotation.RequiresExtension

/** An open page: its size in PDF points, rendering, and text search where the device has it. */
internal interface BackendPage : AutoCloseable {
    val width: Int
    val height: Int

    /** Draws the page into [bitmap] through [matrix] (page points to bitmap pixels). */
    fun render(bitmap: Bitmap, matrix: Matrix)

    /** Each match's boxes, in page points; empty if the page has no text layer or this device can't search. */
    fun search(query: String): List<List<RectF>>

    override fun close()
}

/** One of Android's PDF renderers, all reached through the same small surface. */
internal interface PdfBackend : AutoCloseable {
    val pageCount: Int

    /** True where Android offers text search for PDFs. */
    val canSearch: Boolean

    fun openPage(index: Int): BackendPage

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
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM -> ModernBackend.open(descriptor, password)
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
private class ModernBackend(private val renderer: PdfRenderer) : PdfBackend {
    override val pageCount: Int get() = renderer.pageCount
    override val canSearch: Boolean get() = true

    override fun openPage(index: Int): BackendPage {
        val page = renderer.openPage(index)
        return object : BackendPage {
            override val width: Int get() = page.width
            override val height: Int get() = page.height
            override fun render(bitmap: Bitmap, matrix: Matrix) =
                page.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            override fun search(query: String): List<List<RectF>> = page.searchText(query).map { it.bounds }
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

    override fun openPage(index: Int): BackendPage {
        val page = renderer.openPage(index)
        return object : BackendPage {
            override val width: Int get() = page.width
            override val height: Int get() = page.height
            override fun render(bitmap: Bitmap, matrix: Matrix) =
                page.render(bitmap, null, matrix, RenderParams.Builder(RenderParams.RENDER_MODE_FOR_DISPLAY).build())
            override fun search(query: String): List<List<RectF>> = page.searchText(query).map { it.bounds }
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
